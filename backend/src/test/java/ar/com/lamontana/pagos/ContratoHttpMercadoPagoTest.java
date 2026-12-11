package ar.com.lamontana.pagos;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.net.http.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class ContratoHttpMercadoPagoTest {
    @Test void cabecerasDestinosYConflictoUsanElAdaptadorReal() throws Exception {
        var http=mock(HttpClient.class);
        var respuesta=mock(HttpResponse.class);
        when(respuesta.statusCode()).thenReturn(200);
        when(respuesta.body()).thenReturn("{}");
        doReturn(respuesta).when(http).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));
        var api=new MercadoPagoApi("");
        ReflectionTestUtils.setField(api,"http",http);
        var crear=UUID.randomUUID(); var cancelar=UUID.randomUUID(); var devolver=UUID.randomUUID();
        String token="token-sintetico";
        api.enviar(token,"/v1/orders",crear,Map.of("type","online"));
        api.enviar(token,"/v1/orders/ORD1/cancel",cancelar,null);
        api.enviar(token,"/v1/orders/ORD1/refund",devolver,Map.of());
        api.consultar(token,"/v1/orders/ORD1");
        api.contracargo(token,"123","456");
        var capturas=ArgumentCaptor.forClass(HttpRequest.class);
        verify(http,times(5)).send(capturas.capture(),any(HttpResponse.BodyHandler.class));
        var solicitudes=capturas.getAllValues();
        var ids=List.of(crear,cancelar,devolver);
        var rutas=List.of("/v1/orders","/v1/orders/ORD1/cancel","/v1/orders/ORD1/refund","/v1/orders/ORD1","/v1/chargebacks/123");
        for(int i=0;i<solicitudes.size();i++){
            var req=solicitudes.get(i);
            assertEquals("https://api.mercadopago.com"+rutas.get(i),req.uri().toString());
            assertEquals("Bearer "+token,req.headers().firstValue("Authorization").orElseThrow());
            assertEquals(i<3?"POST":"GET",req.method());
            if(i<3)assertEquals(ids.get(i).toString(),req.headers().firstValue("X-Idempotency-Key").orElseThrow());
            else assertTrue(req.headers().firstValue("X-Idempotency-Key").isEmpty());
        }
        assertEquals("456",solicitudes.get(4).headers().firstValue("X-Caller-Id").orElseThrow());
        when(respuesta.statusCode()).thenReturn(409);
        when(respuesta.body()).thenReturn("{\"errors\":[{\"code\":\"idempotency_key_already_used\"}]}");
        var error=assertThrows(MercadoPagoApi.ErrorProveedor.class,()->api.enviar(token,"/v1/orders",crear,Map.of("type","online")));
        assertEquals(409,error.codigo);
        assertEquals("idempotency_key_already_used",error.causa);
    }
}
