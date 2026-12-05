package ar.com.lamontana.pagos;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class MercadoPagoApi {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final String keyFile;
    MercadoPagoApi(@Value("${LM_MP_KEY_FILE:}") String keyFile) { this.keyFile = keyFile; }

    JsonNode consultar(String token, String path) { return llamar(token,path,null,null,null); }
    JsonNode enviar(String token, String path, UUID operacion, Object body) { return llamar(token,path,operacion,body,null); }

    static class ErrorProveedor extends ResponseStatusException {
        final int codigo;
        final String causa;
        ErrorProveedor(int codigo,String causa) {
            super(HttpStatus.BAD_GATEWAY,"Mercado Pago no confirmó la operación.");
            this.codigo=codigo; this.causa=causa;
        }
    }
    JsonNode contracargo(String token,String id,String vendedor){
        return llamar(token,"/v1/chargebacks/"+id,null,null,vendedor);
    }
    private JsonNode llamar(String token,String path,UUID op,Object body,String vendedor) {
        var req=HttpRequest.newBuilder(URI.create("https://api.mercadopago.com"+path))
            .timeout(Duration.ofSeconds(10)).header("Authorization","Bearer "+token).header("Accept","application/json");
        if(vendedor!=null)req.header("X-Caller-Id",vendedor);
        if (op!=null) req.header("X-Idempotency-Key",op.toString()).header("Content-Type","application/json")
            .POST(body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        try {
            var res=http.send(req.build(),HttpResponse.BodyHandlers.ofString());
            if(res.statusCode()/100!=2) {
                String code="";
                try { var error=JSON.readTree(res.body()); code=error.path("errors").path(0).path("code").asString(""); }
                catch(RuntimeException ignored) { /* Some upstream errors have no JSON body. */ }
                throw new ErrorProveedor(res.statusCode(),code);
            }
            return JSON.readTree(res.body());
        } catch(InterruptedException e) { Thread.currentThread().interrupt(); throw new ErrorProveedor(503,""); }
        catch(IOException e) { throw new ErrorProveedor(503,""); }
    }
    byte[] sellar(String valor,String contexto) { return cifrar(true,valor.getBytes(StandardCharsets.UTF_8),contexto); }
    String abrir(byte[] valor,String contexto) { return new String(cifrar(false,valor,contexto),StandardCharsets.UTF_8); }
    private byte[] cifrar(boolean guardar,byte[] valor,String contexto) {
        try {
            if(keyFile.isBlank()) throw new IOException();
            byte[] clave=Files.readAllBytes(Path.of(keyFile));
            if(clave.length!=32) throw new IOException();
            var iv=guardar?new byte[12]:Arrays.copyOfRange(valor,0,12);
            if(guardar)new SecureRandom().nextBytes(iv);
            var cipher=Cipher.getInstance("AES/GCM/NoPadding");
            try { cipher.init(guardar?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,new SecretKeySpec(clave,"AES"),new GCMParameterSpec(128,iv)); }
            finally { Arrays.fill(clave,(byte)0); }
            cipher.updateAAD(contexto.getBytes(StandardCharsets.UTF_8));
            if(!guardar)return cipher.doFinal(valor,12,valor.length-12);
            byte[] sealed=cipher.doFinal(valor);
            return ByteBuffer.allocate(12+sealed.length).put(iv).put(sealed).array();
        } catch(GeneralSecurityException|IOException|IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Revisá la clave privada de esta instalación.");
        }
    }
    static boolean firmaValida(String clave,String id,String request,String header,Instant ahora) {
        if(header==null||header.length()>512||request==null||!request.matches("[A-Za-z0-9_-]{1,128}")||!recurso(id))return false;
        String ts=null,firma=null;
        for(String part:header.split(",")){
            String[] kv=part.strip().split("=",2);
            if(kv.length!=2)return false;
            if(kv[0].equals("ts")){if(ts!=null)return false;ts=kv[1];}
            if(kv[0].equals("v1")){if(firma!=null)return false;firma=kv[1];}
        }
        if(ts==null||!ts.matches("[0-9]{10}|[0-9]{13}")||firma==null||!firma.matches("[a-fA-F0-9]{64}"))return false;
        long tiempo=Long.parseLong(ts)/(ts.length()==13?1000:1);
        if(Math.abs(ahora.getEpochSecond()-tiempo)>600)return false;
        try {
            var mac=Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(clave.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            String manifest="id:"+id.toLowerCase(Locale.ROOT)+";request-id:"+request+";ts:"+ts+";";
            return MessageDigest.isEqual(mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)),HexFormat.of().parseHex(firma));
        } catch(GeneralSecurityException e){throw new IllegalStateException(e);}
    }
    static boolean recurso(String id){return id!=null&&id.matches("[A-Za-z0-9_-]{1,100}");}
    static String checkout(JsonNode orden){
        String url=orden.path("checkout_url").asString("");
        URI uri=URI.create(url);
        if(!"https".equals(uri.getScheme())||uri.getRawUserInfo()!=null||uri.getPort()!=-1||
           !Set.of("www.mercadopago.com.ar","sandbox.mercadopago.com.ar").contains(Objects.toString(uri.getHost(),""))||
           !uri.getPath().startsWith("/checkout/"))throw new ErrorProveedor(502,"checkout");
        return url;
    }
    static BigDecimal dinero(JsonNode n,String field){
        String s=n.path(field).asString("");
        return s.matches("[0-9]{1,17}(\\.[0-9]{1,2})?")?new BigDecimal(s):BigDecimal.valueOf(-1);
    }
}
