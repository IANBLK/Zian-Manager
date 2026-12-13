package com.ianblk.zianmanager.streamer;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class TwitchPlatformTest {
    @TempDir Path dir;
    HttpServer server;
    final List<String> seen = Collections.synchronizedList(new ArrayList<>());
    volatile int streamsStatus = 200;
    static final StreamPlatform.Channel MAIN = new StreamPlatform.Channel("", "zianblk");

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/token", ex -> { seen.add("token " + new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)); reply(ex, 200, "{\"access_token\":\"AT-secret-1\",\"refresh_token\":\"RT-secret-2\",\"expires_in\":3600}"); });
        server.createContext("/helix/users", ex -> {
            var q = ex.getRequestURI().getQuery(); seen.add("users " + q + " " + ex.getRequestHeaders().getFirst("Authorization"));
            reply(ex, 200, q == null ? "{\"data\":[{\"id\":\"7\",\"login\":\"ZianBot\"}]}" : "{\"data\":[{\"id\":\"9\",\"login\":\"zianblk\"},{\"id\":\"10\",\"login\":\"otro\"}]}");
        });
        server.createContext("/helix/chat/chatters", ex -> {
            var q = ex.getRequestURI().getQuery(); seen.add("chatters " + q);
            if (q.contains("broadcaster_id=10")) { reply(ex, 403, "{\"status\":403,\"message\":\"The user in moderator_id is not one of the broadcaster's moderators.\"}"); return; }
            reply(ex, 200, q.contains("after=c1") ? "{\"data\":[{\"user_id\":\"3\",\"user_login\":\"tres\"}],\"pagination\":{}}" : "{\"data\":[{\"user_id\":\"1\",\"user_login\":\"uno\"},{\"user_id\":\"2\",\"user_login\":\"dos\"}],\"pagination\":{\"cursor\":\"c1\"}}");
        });
        server.createContext("/helix/streams", ex -> { seen.add("streams " + ex.getRequestURI().getQuery()); reply(ex, streamsStatus, streamsStatus == 200 ? "{\"data\":[{\"type\":\"live\",\"user_login\":\"ZianBLK\"}]}" : "{\"status\":500,\"message\":\"boom RT-secret-2 y client-secret-x\"}"); });
        server.start();
    }
    @AfterEach void stop() { server.stop(0); }

    static void reply(com.sun.net.httpserver.HttpExchange ex, int code, String body) throws java.io.IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8); ex.getResponseHeaders().add("Content-Type", "application/json"); ex.sendResponseHeaders(code, bytes.length); ex.getResponseBody().write(bytes); ex.close();
    }
    TwitchPlatform platform(Path secrets) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        return new TwitchPlatform(secrets, dir.resolve("sin-broadcaster.json"), "zianblk", base + "/helix", base + "/token", "ws://127.0.0.1:1/ws", HttpClient.newHttpClient());
    }
    Path secrets(String json) throws Exception { var f = dir.resolve("secrets/twitch-bot.json"); Files.createDirectories(f.getParent()); Files.writeString(f, json); return f; }

    @Test void refreshesRewritesOnlyRefreshTokenPaginatesChattersAndQueriesLiveOnce() throws Exception {
        var f = secrets("{\"client_id\":\"cid-1234\",\"client_secret\":\"client-secret-x\",\"refresh_token\":\"RT-old-1234\",\"nota\":\"se conserva\"}");
        var t = platform(f);
        assertEquals(Set.of("zianblk"), t.live(List.of(MAIN, new StreamPlatform.Channel("", "otro"))));
        assertEquals(1, seen.stream().filter(s -> s.startsWith("streams ")).count(), "un solo Get Streams");
        assertTrue(seen.stream().anyMatch(s -> s.startsWith("streams ") && s.contains("user_login=zianblk") && s.contains("user_login=otro")));
        var chatters = t.chatters(MAIN);
        assertEquals(List.of("1", "2", "3"), chatters.stream().map(StreamPlatform.Chatter::id).toList());
        var written = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
        assertEquals("RT-secret-2", written.get("refresh_token").getAsString());
        assertEquals("client-secret-x", written.get("client_secret").getAsString());
        assertEquals("se conserva", written.get("nota").getAsString());
        assertTrue(seen.stream().anyMatch(s -> s.startsWith("token ") && s.contains("grant_type=refresh_token") && s.contains("refresh_token=RT-old-1234")));
        assertTrue(seen.stream().anyMatch(s -> s.contains("broadcaster_id=9") && s.contains("moderator_id=7") && s.contains("first=1000")));
        try (var files = Files.list(f.getParent())) { assertEquals(1, files.count(), "sin archivos temporales"); }
    }

    @Test void forbiddenChannelIsReportedWithoutBreakingTheOthers() throws Exception {
        var t = platform(secrets("{\"client_id\":\"cid-1234\",\"client_secret\":\"client-secret-x\",\"refresh_token\":\"RT-old-1234\"}"));
        assertThrows(StreamPlatform.Forbidden.class, () -> t.chatters(new StreamPlatform.Channel("10", "otro")));
        assertEquals(3, t.chatters(MAIN).size());
        assertEquals("zianbot", t.account(), "el aviso nombra a la cuenta bot sacada de /users");
        assertNotEquals(StreamPlatform.State.ERROR, t.status().state(), "un 403 de un canal no marca error global");
    }

    @Test void errorsNeverContainSecrets() throws Exception {
        var t = platform(secrets("{\"client_id\":\"cid-1234\",\"client_secret\":\"client-secret-x\",\"refresh_token\":\"RT-old-1234\"}"));
        streamsStatus = 500;
        var error = assertThrows(java.io.IOException.class, () -> t.live(List.of(MAIN)));
        for (var secret : List.of("RT-secret-2", "client-secret-x", "AT-secret-1", "RT-old-1234"))
            assertFalse(error.getMessage().contains(secret), error.getMessage());
        assertFalse((t.status().detail() + t.status().args()).contains("RT-secret-2"));
        assertEquals(StreamPlatform.State.ERROR, t.status().state());
        assertTrue(t.clean("Authorization: Bearer abcdefghijklmnop").contains("***"));
    }

    @Test void missingOrIncompleteSecretsNameTheFieldNotTheValue() throws Exception {
        var none = platform(dir.resolve("nada.json"));
        assertTrue(assertThrows(java.io.IOException.class, () -> none.live(List.of(MAIN))).getMessage().contains("secrets_missing"));
        var partial = platform(secrets("{\"client_id\":\"cid-1234\",\"refresh_token\":\"RT-old-1234\"}"));
        var message = assertThrows(java.io.IOException.class, () -> partial.live(List.of(MAIN))).getMessage();
        assertTrue(message.contains("client_secret"));
        assertFalse(message.contains("RT-old-1234"));
    }
}
