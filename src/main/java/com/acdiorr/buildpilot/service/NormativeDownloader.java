package com.acdiorr.buildpilot.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.*;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

@Component
public class NormativeDownloader {
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    public record Download(byte[] bytes, String mediaType, String resolvedUrl) {}
    private final Set<String> hosts;
    public NormativeDownloader(@Value("${buildpilot.normative.download-hosts:monumentos.zacatecas.gob.mx,www.congresozac.gob.mx,www.sombrerete.gob.mx}") String hosts) {
        this.hosts = Arrays.stream(hosts.split(",")).map(String::trim).map(s -> s.toLowerCase(Locale.ROOT))
            .filter(s -> !s.isEmpty()).collect(Collectors.toUnmodifiableSet());
    }
    public Set<String> allowedHosts() { return hosts; }
    public URI checkedUri(String raw) throws IOException {
        URI uri;
        try { uri = URI.create(raw); }
        catch (RuntimeException e) { throw new IOException("URL inválida."); }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
            || uri.getUserInfo() != null || uri.getFragment() != null
            || (uri.getPort() != -1 && uri.getPort() != 443)
            || !hosts.contains(uri.getHost().toLowerCase(Locale.ROOT)))
            throw new IOException("La descarga exige HTTPS y un host autorizado por el administrador del servidor.");
        for (var address : InetAddress.getAllByName(uri.getHost())) {
            byte[] b = address.getAddress();
            boolean privateV6 = b.length == 16 && (b[0] & 0xfe) == 0xfc;
            boolean sharedV4 = b.length == 4 && (b[0] & 255) == 100 && ((b[1] & 255) >= 64 && (b[1] & 255) <= 127);
            if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress() || privateV6 || sharedV4)
                throw new IOException("El destino de descarga no puede ser una dirección privada o local.");
        }
        return uri;
    }
    public Download fetch(String raw) throws IOException {
        URI uri = checkedUri(raw);
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        for (int redirects = 0; redirects <= 2; redirects++) {
            var connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("Accept", "application/pdf,text/plain");
            try {
                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = connection.getHeaderField("Location");
                    if (location == null || redirects == 2) throw new IOException("Redirección no resoluble o límite de redirecciones.");
                    try { uri = checkedUri(uri.resolve(location).toString()); }
                    catch (IllegalArgumentException e) { throw new IOException("Redirección inválida."); }
                    continue;
                }
                if (status != 200) throw new IOException("La fuente respondió HTTP " + status + ".");
                if (connection.getContentLengthLong() > MAX_BYTES) throw new IOException("El documento excede 8 MiB.");
                try (var in = connection.getInputStream(); var out = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        if (System.nanoTime() > deadline) throw new IOException("Se agotó el tiempo de descarga.");
                        if (out.size() + count > MAX_BYTES) throw new IOException("El documento excede 8 MiB.");
                        out.write(buffer, 0, count);
                    }
                    return new Download(out.toByteArray(), connection.getContentType(), uri.toString());
                }
            } finally { connection.disconnect(); }
        }
        throw new IOException("No se pudo obtener el documento.");
    }
}
