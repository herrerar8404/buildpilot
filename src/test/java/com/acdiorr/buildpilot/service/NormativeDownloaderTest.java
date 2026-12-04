package com.acdiorr.buildpilot.service;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;
class NormativeDownloaderTest {
    @Test void rejectsUnapprovedHostsCredentialsPortsAndNonHttpsBeforeDownloading() {
        var fetcher=new NormativeDownloader("www.sombrerete.gob.mx");
        for(String uri:new String[]{"http://www.sombrerete.gob.mx/a.pdf","https://evil.invalid/a.pdf","https://user:secret@www.sombrerete.gob.mx/a.pdf","https://www.sombrerete.gob.mx:444/a.pdf","file:///etc/passwd"})
            assertThrows(IOException.class,()->fetcher.checkedUri(uri));
    }
    @Test void explicitlyListedLocalHostsStillCannotReachLocalNetwork() {
        var fetcher=new NormativeDownloader("localhost,127.0.0.1");
        assertThrows(IOException.class,()->fetcher.checkedUri("https://localhost/a.pdf"));
        assertThrows(IOException.class,()->fetcher.checkedUri("https://127.0.0.1/a.pdf"));
    }
}
