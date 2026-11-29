package ar.com.lamontana.asistencia;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class EvidenciaYG {
    static final long DIA = 86_400_000L;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Los tiempos firmados por YG están expresados en milisegundos UTC. */
    static JsonNode verificar(String jws, JsonNode claves, String cliente, String instalacion, long ahora, boolean admitirVencida) {
        try {
            String[] partes = jws.split("\\.", -1);
            if (partes.length != 3) throw new IllegalArgumentException();
            var decoder = Base64.getUrlDecoder();
            JsonNode header = JSON.readTree(decoder.decode(partes[0]));
            if (!"EdDSA".equals(header.path("alg").asString()) || !"JWT".equals(header.path("typ").asString())) throw new IllegalArgumentException();
            var kid = header.path("kid").asString();
            JsonNode llave = null;
            for (var key : claves.path("keys"))
                if (key.path("kid").asString().equals(kid) && "Ed25519".equals(key.path("algorithm").asString())) llave = key;
            if (llave == null) throw new IllegalArgumentException();
            String pem = llave.path("publicKeyPem").asString().replace("-----BEGIN PUBLIC KEY-----","").replace("-----END PUBLIC KEY-----","").strip();
            PublicKey publica = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getMimeDecoder().decode(pem)));
            var firma = Signature.getInstance("Ed25519");
            firma.initVerify(publica);
            firma.update((partes[0]+"."+partes[1]).getBytes(StandardCharsets.US_ASCII));
            if (!firma.verify(decoder.decode(partes[2]))) throw new IllegalArgumentException();
            JsonNode body = JSON.readTree(decoder.decode(partes[1]));
            long hora = entero(body, "serverTime");
            String estado = body.path("supportStatus").asString();
            if (entero(body,"version") != 1 || !"yg-soluciones".equals(body.path("issuer").asString()) ||
                !"la-montana".equals(body.path("audience").asString()) || !"perpetual".equals(body.path("baseLicense").asString()) ||
                !cliente.equals(body.path("clientId").asString()) || !instalacion.equals(body.path("installationId").asString()) ||
                !Set.of("active","suspended","pending").contains(estado) || !body.path("productActivated").isBoolean() ||
                body.path("productActivated").asBoolean() != estado.equals("active") ||
                hora <= 0 || hora > ahora + 300_000 || entero(body,"lastValidatedAt") != hora ||
                entero(body,"nextCheckAt") != hora + DIA || entero(body,"validUntil") != hora + 7*DIA ||
                (!admitirVencida && hora + 7*DIA <= ahora)) throw new IllegalArgumentException();
            return body;
        } catch (RuntimeException | GeneralSecurityException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "YG no entregó una evidencia válida para esta instalación.");
        }
    }

    private static long entero(JsonNode node, String key) {
        if (!node.path(key).isIntegralNumber() || !node.path(key).canConvertToLong()) throw new IllegalArgumentException();
        return node.path(key).asLong();
    }
}
