package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.NormativeRequests.*;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.SystemType;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class NormativeCatalogService {
    private final JdbcTemplate sql;
    private final ObjectMapper json;
    private final ProjectRepository projects;
    private final StructuralChangeTracker changes;
    private final NormativeDownloader downloader;

    public record Document(Long id, String key, Long revisionNumber, DocumentMetadata metadata,
        String retrievalState, String sha256, Integer bytes, String mediaType, String resolvedUrl,
        String retrievalError, String verificationState, String actor, Instant createdAt) {}
    public record Profile(Long id, String key, Long revisionNumber, ProfileMetadata metadata,
        String snapshotHash, ProfileState state, List<Document> documents, List<String> pending,
        String actor, Instant createdAt) {}
    public record Context(Long id, Long revisionNumber, Location location, Profile profile,
        String reason, String actor, Instant createdAt) {}
    public record ContextHistory(Context current, List<Context> history, Location suggestion) {}
    public record Audit(Long id, String entityKind, Long entityId, String action, String fromState,
        String toState, String reason, String actor, Instant createdAt) {}
    public record Eligibility(boolean eligible, Long profileVersionId, String capability,
        List<String> reasons) {}
    public record FileContent(byte[] bytes, String mediaType, String sha256) {}

    private static final String DOCUMENT_COLUMNS = "id,document_key,revision_number,metadata_json,retrieval_state,content_sha256,content_size,media_type,resolved_url,retrieval_error,actor,created_at";

    private StructuralConflictException invalid(String message) {
        return new StructuralConflictException(message);
    }
    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String normalized(String value) { return value == null ? "" : value.trim().toLowerCase(Locale.ROOT); }
    private void lockCatalog() {
        sql.queryForObject("select id from normative_catalog_lock where id=1 for update", Integer.class);
    }
    private long latest(String table, String column, String key) {
        Long n = sql.queryForObject("select coalesce(max(revision_number),0) from " + table + " where " + column + "=?", Long.class, key);
        return n == null ? 0 : n;
    }
    private void expected(Long expected, long actual) {
        if (expected == null || expected != actual) throw invalid("La versión cambió; recarga antes de guardar. No se sobrescribe el historial.");
    }
    private void territory(Territory t) {
        if (t.scope() != Scope.COUNTRY && blank(t.region())) throw invalid("El alcance regional o municipal exige estado/provincia.");
        if (t.scope() == Scope.MUNICIPALITY && blank(t.municipality())) throw invalid("El alcance municipal exige municipio.");
        if (t.scope() == Scope.COUNTRY && (!blank(t.region()) || !blank(t.municipality()))) throw invalid("Un alcance de país no debe declarar solo una subdivisión.");
        if (t.scope() == Scope.REGION && !blank(t.municipality())) throw invalid("Un alcance regional no debe limitarse silenciosamente a un municipio.");
    }
    private void location(Location l) {
        if ((!blank(l.region()) || !blank(l.municipality()) || !blank(l.locality()))
            && (blank(l.countryCode()) || blank(l.country()))) throw invalid("Completa país y código para registrar estado o municipio.");
        if ((!blank(l.municipality()) || !blank(l.locality())) && blank(l.region())) throw invalid("Completa estado/provincia para registrar municipio o localidad.");
        if (!blank(l.locality()) && blank(l.municipality())) throw invalid("Completa el municipio de la localidad.");
        if ((l.latitude() == null) != (l.longitude() == null)) throw invalid("Captura ambas coordenadas o deja ambas pendientes.");
        if (blank(l.countryCode()) != blank(l.country())) throw invalid("País y código deben capturarse juntos.");
    }
    private void audit(String kind, Long id, String action, String from, String to, String reason, String actor) {
        sql.update("insert into normative_audit(entity_kind,entity_id,action,from_state,to_state,reason,actor,created_at) values (?,?,?,?,?,?,?,?)",
            kind, id, action, from, to, reason, actor, java.sql.Timestamp.from(Instant.now()));
    }
    private Document documentRow(ResultSet r, int ignored) throws SQLException {
        return new Document(r.getLong("id"), r.getString("document_key"), r.getLong("revision_number"),
            json.readValue(r.getString("metadata_json"), DocumentMetadata.class), r.getString("retrieval_state"),
            r.getString("content_sha256"), r.getInt("content_size"), r.getString("media_type"),
            r.getString("resolved_url"), r.getString("retrieval_error"), "UNVERIFIED",
            r.getString("actor"), r.getTimestamp("created_at").toInstant());
    }
    @Transactional(readOnly=true)
    public List<Document> documents(String query, String key) {
        String q = query == null ? "" : query.trim();
        if (q.length() > 200 || (key != null && key.length() > 80)) throw invalid("Filtro demasiado largo.");
        return sql.query("select " + DOCUMENT_COLUMNS + " from normative_documents where (?='' or metadata_json ilike '%' || ? || '%') and (cast(? as text) is null or document_key=?) order by id desc",
            this::documentRow, q, q, key, key);
    }
    @Transactional(readOnly=true)
    public Document document(Long id) {
        return sql.query("select " + DOCUMENT_COLUMNS + " from normative_documents where id=?", this::documentRow, id)
            .stream().findFirst().orElseThrow(() -> invalid("Documento normativo inexistente."));
    }
    private String media(byte[] bytes, String declared) {
        if (bytes == null || bytes.length == 0 || bytes.length > NormativeDownloader.MAX_BYTES) throw invalid("El archivo debe tener entre 1 byte y 8 MiB.");
        String type = declared == null ? "" : declared.split(";",2)[0].trim().toLowerCase(Locale.ROOT);
        if (type.equals("application/pdf") && bytes.length >= 5
            && new String(bytes,0,5,StandardCharsets.US_ASCII).equals("%PDF-")) return type;
        if (type.equals("text/plain")) {
            try {
                var text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
                if (text.indexOf('\0') < 0) return type;
            } catch (CharacterCodingException ignored) { /* Invalid bytes are rejected below. */ }
        }
        throw invalid("Formato incompatible: solo PDF con cabecera válida o texto UTF-8, servidos como descarga.");
    }
    private String sha(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    @Transactional
    public Document createDocument(DocumentRequest request, String actor) {
        lockCatalog();
        expected(request.expectedRevision(), latest("normative_documents","document_key",request.key()));
        var m = request.metadata();
        territory(m.territory());
        if (m.effectiveFrom() != null && m.effectiveUntil() != null && m.effectiveUntil().isBefore(m.effectiveFrom())) throw invalid("El intervalo de vigencia declarado es incoherente.");
        if (!blank(m.sourceUrl())) {
            try { var uri = java.net.URI.create(m.sourceUrl());
                if (!List.of("https","http").contains(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo()!=null) throw new IllegalArgumentException();
            } catch (RuntimeException e) { throw invalid("La referencia URL debe ser HTTP/HTTPS sin credenciales."); }
        }
        byte[] content = null;
        String type = null, resolved = null, error = null, state = "REFERENCE_ONLY";
        if (request.mode() != DocumentMode.REFERENCE && !Boolean.TRUE.equals(m.storageAllowed())) throw invalid("Las condiciones declaradas no autorizan almacenar el archivo; conserva solo la referencia.");
        if (request.mode() == DocumentMode.UPLOAD) {
            if (blank(request.contentBase64())) throw invalid("Falta el archivo adjunto.");
            try { content = Base64.getDecoder().decode(request.contentBase64()); }
            catch (IllegalArgumentException e) { throw invalid("Contenido base64 inválido."); }
            type = media(content, request.mediaType());
            state = "STORED";
        } else if (request.mode() == DocumentMode.DOWNLOAD) {
            if (blank(m.sourceUrl())) throw invalid("Falta la URL de descarga.");
            if (!blank(request.contentBase64())) throw invalid("No combines archivo adjunto y descarga remota.");
            try {
                var fetched = downloader.fetch(m.sourceUrl());
                type = media(fetched.bytes(), fetched.mediaType());
                content = fetched.bytes();
                resolved = fetched.resolvedUrl();
                state = "STORED";
            } catch (IOException | StructuralConflictException e) {
                content = null;
                type = null;
                state = "DOWNLOAD_FAILED";
                error = e instanceof IOException ? "No se pudo obtener el archivo: " + safeDownloadError(e.getMessage()) : e.getMessage();
            }
        } else if (!blank(request.contentBase64())) throw invalid("Una referencia no puede incluir bytes de archivo.");
        Long id = sql.queryForObject("insert into normative_documents(document_key,revision_number,metadata_json,retrieval_state,content,media_type,content_sha256,content_size,resolved_url,retrieval_error,actor,created_at) values (?,?,?,?,?,?,?,?,?,?,?,?) returning id", Long.class,
            request.key(), request.expectedRevision()+1, json.writeValueAsString(m), state, content, type,
            content == null ? null : sha(content), content == null ? 0 : content.length, resolved, error, actor, java.sql.Timestamp.from(Instant.now()));
        audit("DOCUMENT",id,"CREATED",null,state,request.reason(),actor);
        return document(id);
    }
    private String safeDownloadError(String message) {
        // Network exceptions may embed URLs, query credentials or proxy details. Keep known policy errors only.
        if (message != null && (message.startsWith("La descarga exige") || message.startsWith("El destino")
            || message.startsWith("La fuente respondió HTTP") || message.startsWith("El documento excede")
            || message.startsWith("Se agotó") || message.startsWith("Redirección"))) return message;
        return "Error de conexión, fuente no disponible o destino no permitido. La referencia se conserva.";
    }
    @Transactional(readOnly=true)
    public FileContent file(Long id, boolean administrator) {
        var doc = document(id);
        if (!doc.metadata().redistributionAllowed() && !administrator) throw new NormativeAccessException("El archivo tiene acceso restringido por sus condiciones de uso; consulta la referencia original o al administrador.");
        if (!doc.retrievalState().equals("STORED")) throw invalid("No hay un archivo almacenado; se conserva la referencia y su estado de obtención.");
        byte[] content = sql.queryForObject("select content from normative_documents where id=?", byte[].class,id);
        if (!Objects.equals(doc.sha256(),sha(content))) throw invalid("La huella del archivo no coincide; descarga bloqueada por integridad.");
        return new FileContent(content,doc.mediaType(),doc.sha256());
    }
    private ProfileState state(Long id) {
        String value = sql.queryForObject("select to_state from normative_audit where entity_kind='PROFILE' and entity_id=? order by id desc limit 1",String.class,id);
        return ProfileState.valueOf(value);
    }
    private Profile profileRow(ResultSet r, int ignored) throws SQLException {
        Long id = r.getLong("id");
        var m = json.readValue(r.getString("metadata_json"),ProfileMetadata.class);
        var documents = m.documentVersionIds().stream().map(this::document).toList();
        List<String> pending = new ArrayList<>();
        if (documents.isEmpty()) pending.add("Faltan documentos de referencia con edición y origen.");
        if (documents.stream().anyMatch(d -> d.sha256()==null)) pending.add("Hay referencias sin archivo/huella disponible; reproducción documental limitada.");
        pending.add("Los metadatos y la vigencia documental están declarados, sin verificación profesional automática.");
        if (blank(m.methodRevision()) || blank(m.engineVersion()) || blank(m.implementationRevision())) pending.add("Faltan revisiones de método, motor o implementación.");
        if (m.implementedClauses().isEmpty() || blank(m.validationReference())) pending.add("Faltan cláusulas implementadas o evidencia de validación/revisión.");
        if (state(id)!=ProfileState.APPROVED) pending.add("Perfil sin aprobación vigente por capacidad.");
        pending.add("No hay capacidades de cálculo registradas como implementadas y validadas en el producto (BP-010/BP-012 a BP-015).");
        return new Profile(id,r.getString("profile_key"),r.getLong("revision_number"),m,r.getString("snapshot_hash"),state(id),documents,List.copyOf(pending),r.getString("actor"),r.getTimestamp("created_at").toInstant());
    }
    @Transactional(readOnly=true)
    public Profile profile(Long id) {
        return sql.query("select * from normative_profiles where id=?",this::profileRow,id).stream().findFirst().orElseThrow(() -> invalid("Perfil normativo inexistente."));
    }
    @Transactional(readOnly=true)
    public List<Profile> profiles(String key) {
        return sql.query("select * from normative_profiles where (cast(? as text) is null or profile_key=?) order by id desc",this::profileRow,key,key);
    }
    @Transactional
    public Profile createProfile(ProfileRequest request, String actor) {
        lockCatalog();
        expected(request.expectedRevision(),latest("normative_profiles","profile_key",request.key()));
        var m = request.metadata();
        territory(m.territory());
        if (new HashSet<>(m.documentVersionIds()).size()!=m.documentVersionIds().size()
            || new HashSet<>(m.capabilities()).size()!=m.capabilities().size()) throw invalid("No repitas documentos o capacidades.");
        var pinnedDocuments = m.documentVersionIds().stream().map(this::document).toList();
        String metadata = json.writeValueAsString(m);
        Map<String,Object> pinnedContent = new TreeMap<>();
        pinnedContent.put("metadata",m);pinnedContent.put("documents",pinnedDocuments);
        String snapshotHash = StructuralRevisionService.hash(json.writeValueAsString(pinnedContent));
        Long id = sql.queryForObject("insert into normative_profiles(profile_key,revision_number,metadata_json,snapshot_hash,actor,created_at) values (?,?,?,?,?,?) returning id",Long.class,
            request.key(),request.expectedRevision()+1,metadata,snapshotHash,actor,java.sql.Timestamp.from(Instant.now()));
        for (Long documentId : m.documentVersionIds()) sql.update("insert into normative_profile_documents(profile_id,document_id) values (?,?)",id,documentId);
        audit("PROFILE",id,"CREATED",null,ProfileState.DRAFT.name(),request.reason(),actor);
        return profile(id);
    }
    @Transactional
    public Profile transition(Long id, TransitionRequest request, String actor) {
        lockCatalog();
        var p = profile(id);
        if (p.state()!=request.expectedState()) throw invalid("El estado cambió; recarga antes de solicitar una transición.");
        if (request.targetState()==ProfileState.APPROVED) throw invalid("No se puede aprobar un perfil sin método/capacidad implementados y validados, evidencia y revisión especializada de BP-010/BP-024.");
        boolean allowed = (p.state()==ProfileState.DRAFT && request.targetState()==ProfileState.IN_REVIEW)
            || (p.state()==ProfileState.IN_REVIEW && request.targetState()==ProfileState.DRAFT)
            || (p.state()!=ProfileState.RETIRED && request.targetState()==ProfileState.RETIRED);
        if (!allowed) throw invalid("Transición no admitida; el contenido se corrige creando una versión nueva.");
        audit("PROFILE",id,"STATE_CHANGED",p.state().name(),request.targetState().name(),request.reason(),actor);
        if (request.targetState()==ProfileState.RETIRED) {
            sql.update("update projects set structural_epoch=structural_epoch+1 where id in (select v.project_id from project_normative_versions v where v.profile_id=? and v.revision_number=(select max(n.revision_number) from project_normative_versions n where n.project_id=v.project_id))",id);
        }
        return profile(id);
    }
    @Transactional(readOnly=true)
    public List<Audit> audit(String kind,Long id) {
        if (!Set.of("DOCUMENT","PROFILE").contains(kind)) throw invalid("Tipo de auditoría inválido.");
        return sql.query("select * from normative_audit where entity_kind=? and entity_id=? order by id desc",(r,n)->new Audit(r.getLong("id"),r.getString("entity_kind"),r.getLong("entity_id"),r.getString("action"),r.getString("from_state"),r.getString("to_state"),r.getString("reason"),r.getString("actor"),r.getTimestamp("created_at").toInstant()),kind,id);
    }
    private Context contextRow(ResultSet r,int ignored) throws SQLException {
        Long profileId = r.getObject("profile_id",Long.class);
        return new Context(r.getLong("id"),r.getLong("revision_number"),json.readValue(r.getString("location_json"),Location.class),profileId==null?null:profile(profileId),r.getString("reason"),r.getString("actor"),r.getTimestamp("created_at").toInstant());
    }
    @Transactional(readOnly=true)
    public ContextHistory context(Long projectId) {
        var project = projects.findById(projectId).orElseThrow(()->new ProjectNotFoundException(projectId));
        var history = sql.query("select * from project_normative_versions where project_id=? order by revision_number desc",this::contextRow,projectId);
        var empty = new Context(null,0L,new Location(null,null,null,null,null,project.getAddress(),null,null),null,null,null,null);
        return new ContextHistory(history.isEmpty()?empty:history.get(0),history,new Location("MX","México","Zacatecas","Sombrerete",null,null,null,null));
    }
    public boolean compatible(Location l,Territory t) {
        return Objects.equals(l.countryCode(),t.countryCode())
            && (t.scope()==Scope.COUNTRY || normalized(l.region()).equals(normalized(t.region())))
            && (t.scope()!=Scope.MUNICIPALITY || normalized(l.municipality()).equals(normalized(t.municipality())));
    }
    @Transactional
    public Context createContext(Long projectId,ProjectContext request) {
        // Same lock order as retirement: catalog first, then project.
        lockCatalog();
        var project = projects.findLockedById(projectId).orElseThrow(()->new ProjectNotFoundException(projectId));
        var current = context(projectId).current();
        expected(request.expectedRevision(),current.revisionNumber());
        location(request.location());
        if (request.profileVersionId()!=null) {
            var profile = profile(request.profileVersionId());
            if (!compatible(request.location(),profile.metadata().territory())) throw invalid("El perfil no es compatible con el país/estado/municipio capturados.");
            if (profile.state()==ProfileState.RETIRED) throw invalid("No se puede seleccionar un perfil retirado.");
        }
        Long id = sql.queryForObject("insert into project_normative_versions(project_id,revision_number,location_json,profile_id,reason,actor,created_at) values (?,?,?,?,?,?,?) returning id",Long.class,
            projectId,current.revisionNumber()+1,json.writeValueAsString(request.location()),request.profileVersionId(),request.reason(),request.capturedBy(),java.sql.Timestamp.from(Instant.now()));
        changes.changed(project);
        return sql.query("select * from project_normative_versions where id=?",this::contextRow,id).get(0);
    }
    @Transactional(readOnly=true)
    public Eligibility eligibility(Long projectId,SystemType capability,int levels,String use) {
        if (levels<1 || levels>2) throw invalid("Número de niveles fuera del alcance del producto.");
        var current = context(projectId).current();
        var profile = current.profile();
        List<String> reasons = new ArrayList<>();
        if (blank(current.location().countryCode()) || blank(current.location().municipality())) reasons.add("Ubicación estructurada incompleta; no se presupone Sombrerete.");
        if (profile==null) reasons.add("No hay perfil normativo seleccionado para el proyecto.");
        else {
            if (!compatible(current.location(),profile.metadata().territory())) reasons.add("Perfil incompatible con la ubicación.");
            if (profile.state()!=ProfileState.APPROVED) reasons.add("El perfil está en estado "+profile.state()+", sin aprobación vigente.");
            if (!profile.metadata().capabilities().contains(capability)) reasons.add("El perfil no incluye la capacidad "+capability+".");
            if (levels>profile.metadata().maxLevels()) reasons.add("El edificio excede los niveles admitidos por el perfil.");
            if (use==null || profile.metadata().uses().stream().noneMatch(u->normalized(u).equals(normalized(use)))) reasons.add("Uso/ocupación no cubierto explícitamente por el perfil.");
            reasons.addAll(profile.pending());
        }
        // No implemented/validated production method exists yet. Metadata cannot create one.
        reasons.add("IMPLEMENTATION_UNAVAILABLE: BP-010/BP-012 a BP-015 no registran un método productivo implementado y validado. Descargar documentos o aprobar metadatos no habilita cálculo.");
        return new Eligibility(false,profile==null?null:profile.id(),capability.name(),List.copyOf(reasons));
    }
    @Transactional(readOnly=true)
    public Map<String,Object> snapshot(Long projectId) {
        var current = context(projectId).current();
        Map<String,Object> snapshot = new TreeMap<>();
        snapshot.put("contextRevision",current.revisionNumber());
        snapshot.put("location",current.location());
        snapshot.put("normativeProfile",current.profile());
        snapshot.put("locationProvenance",current.id()==null?"LEGACY_ADDRESS_ONLY_UNKNOWN_JURISDICTION":"DECLARED_BY_CAPTURE_OWNER");
        return snapshot;
    }
}
