package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.dto.NormativeRequests.*;
import com.acdiorr.buildpilot.dto.StructuralRevisionRequest.*;
import com.acdiorr.buildpilot.entity.enums.ProjectStatus;
import com.acdiorr.buildpilot.exception.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"buildpilot.normative.admin-token=bp028-test-catalog-token-1234567890","buildpilot.normative.admin-identity=Administrador de prueba"})
@AutoConfigureMockMvc
class NormativeCatalogIntegrationTest {
    static final String TOKEN="bp028-test-catalog-token-1234567890";
    @Autowired NormativeCatalogService catalog;
    @Autowired StructuralRevisionService structure;
    @Autowired StructuralLoadService loads;
    @Autowired MasonryDossierService masonry;
    @Autowired ProjectService projects;
    @Autowired JdbcTemplate sql;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockitoBean NormativeDownloader downloader;
    Long project;
    String unique;
    @BeforeEach void setup() {
        unique="t-"+UUID.randomUUID();
        project=projects.createProject(ProjectRequestDto.builder().projectName("BP028").clientName("Test")
            .status(ProjectStatus.PENDING).address("Dirección histórica sin municipio confirmado").build()).getId();
        when(downloader.allowedHosts()).thenReturn(Set.of("example.invalid"));
    }
    @AfterEach void cleanup() { projects.deleteProject(project); }
    Territory territory(String municipality) { return new Territory(Scope.MUNICIPALITY,"MX","México","Zacatecas",municipality); }
    Location location(String municipality) { return new Location("MX","México","Zacatecas",municipality,null,"Sitio declarado",null,null); }
    DocumentMetadata metadata(boolean store,boolean distribute) {
        return new DocumentMetadata("Norma sintética para prueba","Emisor de prueba",territory("Sombrerete"),"Fixture","2026",LocalDate.of(2026,1,1),null,null,null,"Sin vigencia verificada","https://example.invalid/document.pdf","Documento sintético",store,distribute,"Fixture propio de prueba; no es una norma aplicable");
    }
    DocumentRequest documentRequest(String key,long expected,DocumentMode mode,boolean store,boolean distribute,byte[] content) {
        return new DocumentRequest(key,expected,mode,metadata(store,distribute),content==null?null:Base64.getEncoder().encodeToString(content),"application/pdf","Captura de prueba");
    }
    byte[] pdf(String text) { return ("%PDF-1.7\n"+text).getBytes(StandardCharsets.UTF_8); }
    NormativeCatalogService.Document document(String key) { return catalog.createDocument(documentRequest(key,0,DocumentMode.UPLOAD,true,true,pdf("Fixture")),"Administrador de prueba"); }
    ProfileMetadata profileMetadata(List<Long> ids,String municipality) {
        return new ProfileMetadata("Perfil sintético",territory(municipality),"2026","Solo pruebas; no habilitar cálculo",2,List.of("Vivienda"),List.of(SystemType.CM1),ids,null,null,null,List.of(),List.of("Sin diseño implementado"),List.of(),"kN, m, s",null);
    }
    NormativeCatalogService.Profile profile(String key,List<Long> ids) {
        return catalog.createProfile(new ProfileRequest(key,0L,profileMetadata(ids,"Sombrerete"),"Borrador de prueba"),"Administrador de prueba");
    }
    NormativeCatalogService.Context context(long expected,String municipality,Long profileId) {
        return catalog.createContext(project,new ProjectContext(expected,location(municipality),profileId,"Captura local","Ubicación de prueba"));
    }
    StructuralRevisionResponse capture(long expected) {
        return structure.create(project,new StructuralRevisionRequest(expected,"Captura local",SystemType.CM1,1,"Vivienda","Sitio",null,null,List.of(),List.of()));
    }
    @Test void oldProjectKeepsItsAddressAndHasNoAssumedMunicipalityOrProfile() {
        var c=catalog.context(project);
        assertEquals(0,c.current().revisionNumber());assertNull(c.current().location().municipality());
        assertEquals("Dirección histórica sin municipio confirmado",c.current().location().address());
        assertNull(c.current().profile());assertTrue(c.history().isEmpty());
        assertEquals("Sombrerete",c.suggestion().municipality());
        assertFalse(catalog.eligibility(project,SystemType.CM1,1,"Vivienda").eligible());
    }
    @Test void locationsAreVersionedAndRestoreDoesNotReviveOldStructuralSnapshots() {
        context(0,"Sombrerete",null);var original=capture(0);
        context(1,"Fresnillo",null);assertTrue(structure.get(project,original.id()).stale());
        context(2,"Sombrerete",null);assertTrue(structure.get(project,original.id()).stale());
        assertEquals(3,catalog.context(project).history().size());
        assertEquals("Sombrerete",((Map<?,?>)original.analysisContext().get("projectNormativeContext")).get("location") instanceof Location l?l.municipality():((Map<?,?>)((Map<?,?>)original.analysisContext().get("projectNormativeContext")).get("location")).get("municipality"));
        assertThrows(StructuralConflictException.class,()->context(1,"Sombrerete",null));
    }
    @Test void frozenStructuredJurisdictionDoesNotRequireDuplicateLegacyText() {
        context(0,"Sombrerete",null);var captured=capture(0);
        assertNull(captured.input().jurisdiction());
        assertFalse(captured.pending().stream().anyMatch(p->p.startsWith("Falta declarar la jurisdicción")));
        context(1,"Fresnillo",null);var old=structure.get(project,captured.id());
        assertTrue(old.stale());assertEquals(captured.analysisContext(),old.analysisContext());
    }
    @Test void hierarchyAndCoordinatePairsAreValidatedWithoutGeocoding() {
        var bad=new Location(null,null,null,"Sombrerete",null,null,null,null);
        assertThrows(StructuralConflictException.class,()->catalog.createContext(project,new ProjectContext(0L,bad,null,"Local","Test")));
        var pair=new Location("MX","México","Zacatecas","Sombrerete",null,null,new BigDecimal("23"),null);
        assertThrows(StructuralConflictException.class,()->catalog.createContext(project,new ProjectContext(0L,pair,null,"Local","Test")));
        assertTrue(catalog.context(project).history().isEmpty());
    }
    @Test void incompatibleProfileIsRejectedWithoutInvalidatingTheSavedSnapshot() {
        var p=profile(unique,List.of());context(0,"Sombrerete",p.id());var snapshot=capture(0);
        assertThrows(StructuralConflictException.class,()->context(1,"Fresnillo",p.id()));
        assertFalse(structure.get(project,snapshot.id()).stale());
    }
    @Test void anUnsupportedLocationStillAllowsProjectCaptureAndStructuralDrafts() {
        context(0,"Municipio sin perfil",null);var snapshot=capture(0);
        assertFalse(snapshot.stale());assertEquals("NOT_RUN",snapshot.executionState());
        assertFalse(catalog.eligibility(project,SystemType.RC1,2,"Vivienda").eligible());
        assertNotNull(projects.findById(project));
    }
    @Test void uploadedBytesHaveRealHashesAndDocumentVersionsNeverOverwrite() {
        byte[] a=pdf("A"),b=pdf("B");
        var first=catalog.createDocument(documentRequest(unique,0,DocumentMode.UPLOAD,true,true,a),"Admin");
        var second=catalog.createDocument(documentRequest(unique,1,DocumentMode.UPLOAD,true,true,b),"Admin");
        assertNotEquals(first.sha256(),second.sha256());assertArrayEquals(a,catalog.file(first.id(),false).bytes());
        assertArrayEquals(b,catalog.file(second.id(),false).bytes());assertEquals("UNVERIFIED",first.verificationState());
        assertEquals(2,catalog.documents(null,unique).size());
        assertThrows(StructuralConflictException.class,()->catalog.createDocument(documentRequest(unique,0,DocumentMode.REFERENCE,false,false,null),"Admin"));
    }
    @Test void storageAndRedistributionRightsAreSeparate() {
        assertThrows(StructuralConflictException.class,()->catalog.createDocument(documentRequest(unique,0,DocumentMode.UPLOAD,false,false,pdf("x")),"Admin"));
        var d=catalog.createDocument(documentRequest(unique,0,DocumentMode.UPLOAD,true,false,pdf("x")),"Admin");
        assertThrows(NormativeAccessException.class,()->catalog.file(d.id(),false));
        assertNotNull(catalog.file(d.id(),true));
        var reference=catalog.createDocument(documentRequest(unique+"-link",0,DocumentMode.REFERENCE,false,false,null),"Admin");
        assertNull(reference.sha256());assertEquals(0,reference.bytes());
    }
    @Test void failedDownloadsKeepTheReferenceAndDoNotInventAFileOrChecksum() throws Exception {
        when(downloader.fetch(anyString())).thenThrow(new IOException("secret URL query should not be returned"));
        var d=catalog.createDocument(documentRequest(unique,0,DocumentMode.DOWNLOAD,true,true,null),"Admin");
        assertEquals("DOWNLOAD_FAILED",d.retrievalState());assertNull(d.sha256());assertEquals(0,d.bytes());
        assertEquals("https://example.invalid/document.pdf",d.metadata().sourceUrl());
        assertFalse(d.retrievalError().contains("secret"));assertThrows(StructuralConflictException.class,()->catalog.file(d.id(),true));
        assertEquals(1,catalog.audit("DOCUMENT",d.id()).size());
    }
    @Test void aDownloadedDocumentRemainsUnverifiedAndCannotEnableCalculation() throws Exception {
        when(downloader.fetch(anyString())).thenReturn(new NormativeDownloader.Download(pdf("Remote"),"application/pdf","https://example.invalid/document.pdf"));
        var d=catalog.createDocument(documentRequest(unique,0,DocumentMode.DOWNLOAD,true,true,null),"Admin");
        var p=profile(unique,List.of(d.id()));context(0,"Sombrerete",p.id());
        assertEquals("STORED",d.retrievalState());assertEquals(ProfileState.DRAFT,p.state());
        assertFalse(catalog.eligibility(project,SystemType.CM1,1,"Vivienda").eligible());
    }
    @Test void malformedOrOversizedUploadsAreRejected() {
        assertThrows(StructuralConflictException.class,()->catalog.createDocument(documentRequest(unique,0,DocumentMode.UPLOAD,true,true,"<html>not PDF</html>".getBytes(StandardCharsets.UTF_8)),"Admin"));
        assertThrows(StructuralConflictException.class,()->catalog.createDocument(documentRequest(unique,0,DocumentMode.UPLOAD,true,true,new byte[NormativeDownloader.MAX_BYTES+1]),"Admin"));
        assertTrue(catalog.documents(null,unique).isEmpty());
    }
    @Test void aNewProfileEditionDoesNotReassignAProjectOrAlterPinnedDocuments() {
        var d=document(unique);var p=profile(unique,List.of(d.id()));context(0,"Sombrerete",p.id());var original=capture(0);
        var secondDoc=catalog.createDocument(documentRequest(unique,1,DocumentMode.UPLOAD,true,true,pdf("Revised")),"Admin");
        var second=catalog.createProfile(new ProfileRequest(unique,1L,profileMetadata(List.of(secondDoc.id()),"Sombrerete"),"Edición nueva"),"Admin");
        assertNotEquals(p.id(),second.id());assertEquals(p.id(),catalog.context(project).current().profile().id());
        assertEquals(d.id(),catalog.context(project).current().profile().documents().get(0).id());
        assertFalse(structure.get(project,original.id()).stale());assertEquals(original.snapshotHash(),structure.get(project,original.id()).snapshotHash());
    }
    @Test void retiringAnAssignedProfileInvalidatesAllDependentStructuralDossiers() {
        var p=profile(unique,List.of());context(0,"Sombrerete",p.id());var r=capture(0);
        var load=loads.create(project,r.id(),new StructuralLoadRequest(0L,"Local",List.of(),List.of(),List.of()));
        masonry.create(project,r.id(),new MasonryDossierRequest(0L,load.id(),"Local",List.of(),List.of()));
        var frozen=r.analysisContext();
        catalog.transition(p.id(),new TransitionRequest(ProfileState.DRAFT,ProfileState.RETIRED,"Retiro de prueba"),"Admin");
        assertTrue(structure.get(project,r.id()).stale());assertTrue(loads.list(project,r.id()).get(0).stale());assertTrue(masonry.list(project,r.id()).get(0).stale());
        assertEquals(frozen,structure.get(project,r.id()).analysisContext());
        assertThrows(StructuralConflictException.class,()->context(1,"Sombrerete",p.id()));
    }
    @Test void reviewRequestsAreAuditedButDoNotConstituteApproval() {
        var p=profile(unique,List.of());var inReview=catalog.transition(p.id(),new TransitionRequest(ProfileState.DRAFT,ProfileState.IN_REVIEW,"Solicitar revisión"),"Admin");
        assertEquals(ProfileState.IN_REVIEW,inReview.state());assertEquals(2,catalog.audit("PROFILE",p.id()).size());
        assertThrows(StructuralConflictException.class,()->catalog.transition(p.id(),new TransitionRequest(ProfileState.DRAFT,ProfileState.RETIRED,"Estado antiguo"),"Admin"));
        assertThrows(StructuralConflictException.class,()->catalog.transition(p.id(),new TransitionRequest(ProfileState.IN_REVIEW,ProfileState.APPROVED,"No sustituye evidencia"),"Admin"));
    }
    @Test void documentsProfilesAuditAndContextHaveDatabaseUpdateProtection() {
        var d=document(unique);var p=profile(unique,List.of(d.id()));var c=context(0,"Sombrerete",p.id());
        for (var entry:Map.of("normative_documents",d.id(),"normative_profiles",p.id(),"project_normative_versions",c.id()).entrySet())
            assertThrows(org.springframework.dao.DataAccessException.class,()->sql.update("update "+entry.getKey()+" set actor='fake' where id=?",entry.getValue()));
        assertThrows(org.springframework.dao.DataAccessException.class,()->sql.update("update normative_audit set reason='fake' where entity_kind='PROFILE' and entity_id=?",p.id()));
    }
    @Test void simultaneousCatalogVersionsHaveExactlyOneWinner() throws Exception {
        var executor=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try {
            Callable<Boolean> save=()->{start.await();try { profile(unique,List.of());return true; } catch (StructuralConflictException e) { return false; }};
            var a=executor.submit(save);var b=executor.submit(save);start.countDown();assertNotEquals(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS));
            assertEquals(1,catalog.profiles(unique).size());
        } finally {executor.shutdownNow();}
    }
    @Test void unimplementedCapabilityIsBlockedEvenIfAReviewedProfileIsPresentAsTestData() {
        var p=profile(unique,List.of());
        sql.update("insert into normative_audit(entity_kind,entity_id,action,from_state,to_state,reason,actor,created_at) values ('PROFILE',?,'TEST_FIXTURE','DRAFT','APPROVED','Fixture only; not a product approval','Test fixture',now())",p.id());
        context(0,"Sombrerete",p.id());var result=catalog.eligibility(project,SystemType.RC1,2,"Industrial");
        assertFalse(result.eligible());assertTrue(result.reasons().stream().anyMatch(s->s.contains("IMPLEMENTATION_UNAVAILABLE")));
        assertTrue(result.reasons().stream().anyMatch(s->s.contains("no incluye la capacidad")));
    }
    @Test void httpCatalogWritesAndRestrictedDownloadsRequirePermission() throws Exception {
        mvc.perform(post("/api/v1/normative/documents").contentType("application/json").content("not even parsed")).andExpect(status().isForbidden());
        var d=catalog.createDocument(documentRequest(unique,0,DocumentMode.UPLOAD,true,false,pdf("Private")),"Admin");
        mvc.perform(get("/api/v1/normative/documents/"+d.id()+"/file")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/normative/documents/"+d.id()+"/file").header("X-Normative-Admin-Token",TOKEN)).andExpect(status().isOk()).andExpect(header().string("X-Document-SHA256",d.sha256())).andExpect(header().string("X-Content-Type-Options","nosniff"));
        var request=documentRequest(unique+"-http",0,DocumentMode.REFERENCE,false,false,null);
        mvc.perform(post("/api/v1/normative/documents").header("X-Normative-Admin-Token",TOKEN).contentType("application/json").content(json.writeValueAsString(request))).andExpect(status().isCreated()).andExpect(jsonPath("$.actor").value("Administrador de prueba"));
    }
    @Test void localAdministratorCannotGrantProfessionalApproval() throws Exception {
        var p=profile(unique,List.of());
        mvc.perform(post("/api/v1/normative/profiles/"+p.id()+"/state").header("X-Normative-Admin-Token",TOKEN).contentType("application/json")
            .content(json.writeValueAsString(new TransitionRequest(ProfileState.DRAFT,ProfileState.APPROVED,"No hay permiso profesional"))))
            .andExpect(status().isForbidden());assertEquals(ProfileState.DRAFT,catalog.profile(p.id()).state());
    }
    @Test void invalidCoordinatesAreRejectedAtTheHttpBoundary() throws Exception {
        var location=new Location("MX","México","Zacatecas","Sombrerete",null,null,new BigDecimal("91"),new BigDecimal("-103"));
        mvc.perform(post("/api/v1/projects/"+project+"/normative").contentType("application/json").content(json.writeValueAsString(new ProjectContext(0L,location,null,"Local","Error de prueba"))))
            .andExpect(status().isBadRequest());assertTrue(catalog.context(project).history().isEmpty());
    }
}
