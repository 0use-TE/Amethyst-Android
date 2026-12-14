package net.kdt.pojavlaunch.authenticator;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// Synchronous protocol client. Only discovery may follow a new endpoint, before credentials are entered.
public final class Yggdrasil {
    private Yggdrasil() {}

    public static final class Failure extends IOException {
        public final int status;
        Failure(int status) {
            super("Yggdrasil HTTP " + status);
            this.status = status;
        }
    }

    public static String endpoint(String address) {
        URI uri = URI.create(address.trim()).normalize();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
                uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null ||
                uri.getPort() > 65535 || uri.getPort() == 0) throw new IllegalArgumentException();
        return "https://" + uri.getRawAuthority().toLowerCase(Locale.ROOT) +
                uri.getRawPath().replaceFirst("/+$", "") + "/";
    }

    public static final class Server {
        public final String url, name, metadata;
        Server(String url, String metadata) throws IOException {
            this.url = url;
            this.metadata = metadata;
            JsonObject root = parse(metadata);
            JsonObject meta = root.getAsJsonObject("meta");
            if (meta == null) throw new IOException("Invalid Yggdrasil metadata");
            name = meta.has("serverName") ? meta.get("serverName").getAsString() : URI.create(url).getHost();
        }
    }

    private static HttpURLConnection open(String address) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(address).toURL().openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setUseCaches(false);
        c.setRequestProperty("Accept", "application/json");
        return c;
    }

    public static Server discover(String address, boolean follow) throws IOException {
        String target = endpoint(address);
        for (int i = 0; i < 5; i++) {
            HttpURLConnection c = open(target);
            try {
                int code = c.getResponseCode();
                String next = c.getHeaderField("X-Authlib-Injector-API-Location");
                if (code >= 300 && code < 400) next = c.getHeaderField("Location");
                if (follow && next != null) {
                    String resolved = endpoint(URI.create(target).resolve(next).toString());
                    if (!resolved.equals(target)) {
                        target = resolved;
                        continue;
                    }
                }
                if (code != 200) throw new Failure(code);
                return new Server(target, read(c));
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static String read(HttpURLConnection c) throws IOException {
        try (InputStream input = c.getInputStream()) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = input.read(buf)) != -1) {
                if (bytes.size() + n > 262144) throw new IOException("Response too large");
                bytes.write(buf, 0, n);
            }
            return bytes.toString("UTF-8");
        }
    }

    private static JsonObject parse(String body) throws IOException {
        try {
            return JsonParser.parseString(body).getAsJsonObject();
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid Yggdrasil response");
        }
    }

    private static JsonObject post(String url, String method, JsonObject data) throws IOException {
        HttpURLConnection c = open(endpoint(url) + "authserver/" + method);
        try {
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setDoOutput(true);
            byte[] bytes = data.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = c.getOutputStream()) {
                out.write(bytes);
            }
            int code = c.getResponseCode();
            if ("validate".equals(method) && (code == 204 || code == 200)) return new JsonObject();
            if (code != 200) throw new Failure(code);
            return parse(read(c));
        } finally {
            c.disconnect();
        }
    }

    private static String required(JsonObject obj, String key) throws IOException {
        if (!obj.has(key) || !obj.get(key).isJsonPrimitive()) throw new IOException("Missing " + key);
        String s = obj.get(key).getAsString();
        if (s.isEmpty() || s.indexOf('\0') >= 0) throw new IOException("Invalid " + key);
        return s;
    }

    public static final class Role {
        public final String id, name;
        Role(JsonObject profile) throws IOException {
            id = required(profile, "id").replace("-", "").toLowerCase(Locale.ROOT);
            name = required(profile, "name");
            if (!id.matches("[a-f0-9]{32}") || name.length() > 64 || name.startsWith("-") ||
                    name.matches(".*[\\p{Cntrl}].*")) throw new IOException("Invalid profile");
        }
    }

    public static final class Session {
        public final String url, access, client;
        public final Role selected;
        public final List<Role> roles = new ArrayList<>();
        Session(String url, JsonObject response, String expectedClient) throws IOException {
            this.url = url;
            access = required(response, "accessToken");
            client = required(response, "clientToken");
            if (!client.equals(expectedClient) || access.equals("0")) throw new IOException("Invalid token response");
            selected = response.has("selectedProfile") && response.get("selectedProfile").isJsonObject()
                    ? new Role(response.getAsJsonObject("selectedProfile")) : null;
            JsonArray available = response.getAsJsonArray("availableProfiles");
            if (available != null) for (JsonElement p : available) roles.add(new Role(p.getAsJsonObject()));
        }

        public Session select(Role role) throws IOException {
            if (!roles.contains(role)) throw new IOException("Unknown role");
            return refresh(url, access, client, role.id, role);
        }
    }

    public static Session login(String url, String username, String password) throws IOException {
        String client = UUID.randomUUID().toString().replace("-", "");
        JsonObject data = new JsonObject();
        JsonObject agent = new JsonObject();
        agent.addProperty("name", "Minecraft");
        agent.addProperty("version", 1);
        data.add("agent", agent);
        data.addProperty("username", username);
        data.addProperty("password", password);
        data.addProperty("clientToken", client);
        return new Session(url, post(url, "authenticate", data), client);
    }

    private static JsonObject tokens(String access, String client) {
        JsonObject data = new JsonObject();
        data.addProperty("accessToken", access);
        data.addProperty("clientToken", client);
        return data;
    }

    public static Session renewIfNeeded(String url, String access, String client, String id) throws IOException {
        try {
            post(url, "validate", tokens(access, client));
            return null;
        } catch (Failure e) {
            if (e.status != 403 && e.status != 401) throw e;
        }
        return refresh(url, access, client, id, null);
    }

    private static Session refresh(String url, String access, String client, String id, Role bind) throws IOException {
        JsonObject data = tokens(access, client);
        if (bind != null) {
            JsonObject profile = new JsonObject();
            profile.addProperty("id", bind.id);
            profile.addProperty("name", bind.name);
            data.add("selectedProfile", profile);
        }
        Session result = new Session(url, post(url, "refresh", data), client);
        if (result.selected == null || !id.equals(result.selected.id)) throw new IOException("Profile mismatch");
        return result;
    }

    public static String digest(byte[] data) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(data))
                hex.append(String.format(Locale.ROOT, "%02x", b & 255));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    public static String key(String url, String user, String id) {
        return "ygg-" + digest((endpoint(url) + "\0" + user + "\0" + id).getBytes(StandardCharsets.UTF_8));
    }
}
