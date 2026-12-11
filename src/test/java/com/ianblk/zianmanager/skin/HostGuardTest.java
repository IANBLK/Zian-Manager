package com.ianblk.zianmanager.skin;

import static org.junit.jupiter.api.Assertions.*;

import com.ianblk.zianmanager.nick.NickException;
import java.net.InetAddress;
import org.junit.jupiter.api.Test;

class HostGuardTest {
    static InetAddress ip(String s) throws java.net.UnknownHostException { return InetAddress.getByName(s); }
    static String key(String url, HostGuard.Resolver r) { return assertThrows(NickException.class, () -> HostGuard.check(url, r)).problem().key().replace("zianmanager.skin.err.", ""); }
    static final HostGuard.Resolver PUBLIC = h -> new InetAddress[] {ip("93.184.216.34")};

    @Test void privateAndLocalAddressesAreRejected() throws Exception {
        for (var s : new String[] {"127.0.0.1", "10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.1", "169.254.169.254", "0.0.0.0", "100.64.0.1", "224.0.0.1", "198.18.0.1", "255.255.255.255", "::1", "::", "fe80::1", "fc00::1", "fd12:3456::1", "::ffff:127.0.0.1", "::ffff:10.0.0.1", "2002::1", "2001:db8::1", "64:ff9b::7f00:1"})
            assertFalse(HostGuard.isPublic(ip(s)), s);
        for (var s : new String[] {"93.184.216.34", "8.8.8.8", "1.1.1.1", "172.32.0.1", "2606:4700:4700::1111"})
            assertTrue(HostGuard.isPublic(ip(s)), s);
    }

    @Test void onlyPublicHttpsWithoutCredentialsOnPort443() throws Exception {
        assertEquals("example.com", HostGuard.check("https://example.com/skin.png", PUBLIC).getHost());
        assertEquals("url_https", key("http://example.com/skin.png", PUBLIC));
        assertEquals("url_https", key("ftp://example.com/a.png", PUBLIC));
        assertEquals("url_https", key("file:///etc/passwd", PUBLIC));
        assertEquals("url_bad", key("https://user:pw@example.com/a.png", PUBLIC));
        assertEquals("url_bad", key("https://example.com:8443/a.png", PUBLIC));
        assertEquals("url_bad", key("not a url", PUBLIC));
        assertEquals("url_bad", key("", PUBLIC));
        assertEquals("url_bad", key("https://" + "a".repeat(600) + ".com/x", PUBLIC));
    }

    @Test void hostsThatResolveToPrivateAddressesAreRejected() throws Exception {
        assertEquals("url_private", key("https://evil.example/a.png", h -> new InetAddress[] {ip("10.0.0.5")}));
        assertEquals("url_private", key("https://evil.example/a.png", h -> new InetAddress[] {ip("93.184.216.34"), ip("127.0.0.1")}));
        assertEquals("url_private", key("https://127.0.0.1/a.png", HostGuard.SYSTEM));
        assertEquals("url_private", key("https://[::1]/a.png", HostGuard.SYSTEM));
        assertEquals("url_private", key("https://169.254.169.254/latest/meta-data", HostGuard.SYSTEM));
        assertEquals("url_unresolved", key("https://nope.example/a.png", h -> { throw new java.net.UnknownHostException(h); }));
        assertEquals("url_unresolved", key("https://nope.example/a.png", h -> new InetAddress[0]));
    }

    @Test void downloadReadsAtMostLimitPlusOne() throws Exception {
        assertEquals(11, SkinFetch.readLimited(new java.io.ByteArrayInputStream(new byte[100]), 10).length);
        assertEquals(5, SkinFetch.readLimited(new java.io.ByteArrayInputStream(new byte[5]), 10).length);
    }
}
