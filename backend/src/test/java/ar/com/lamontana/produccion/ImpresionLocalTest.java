package ar.com.lamontana.produccion;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ImpresionLocalTest {
 @TempDir Path temp;
 static ColaLocal.Capacidades caps(boolean color,boolean duplex,int copies){return new ColaLocal.Capacidades("q","usb:equipo",color,duplex,copies,List.of(new ColaLocal.Papel("iso_a4_210x297mm",21000,29700)));}
 @Test void opcionesNoDegradanSilenciosamenteElTrabajo(){
  var c=caps(true,true,99);
  assertThat(ImpresionLocalService.opciones(c,29700,21000,2,true,true)).isEqualTo(new ColaLocal.Opciones(2,true,true,"iso_a4_210x297mm",4));
  assertThatThrownBy(()->ImpresionLocalService.opciones(caps(false,true,99),21000,29700,1,true,false)).hasMessageContaining("no admite");
  assertThatThrownBy(()->ImpresionLocalService.opciones(caps(true,false,99),21000,29700,1,false,true)).hasMessageContaining("no admite");
  assertThatThrownBy(()->ImpresionLocalService.opciones(c,21000,29700,100,false,false)).hasMessageContaining("no admite");
  assertThatThrownBy(()->ImpresionLocalService.opciones(c,14800,21000,1,false,false)).hasMessageContaining("formato");
 }
 @Test void reinicioConservaIdentidadPeroRestauracionLaRenueva()throws Exception{
  var a=new ColaLocal("/bin/true",temp.resolve("impresion").toString(),"");UUID first=a.instalacion();
  assertThat(new ColaLocal("/bin/true",temp.resolve("impresion").toString(),"").instalacion()).isEqualTo(first);
  Files.writeString(temp.resolve("impresion-restaurada"),"restauración");
  assertThat(new ColaLocal("/bin/true",temp.resolve("impresion").toString(),"").instalacion()).isNotEqualTo(first);
  assertThat(temp.resolve("impresion-restaurada")).doesNotExist();
 }
 @Test void documentoCambiadoOReciboAjenoNoSeEnvian()throws Exception{
  var c=new ColaLocal("/bin/true",temp.resolve("impresion").toString(),"");var job=UUID.randomUUID();var pdf=temp.resolve("origen.pdf");Files.writeString(pdf,"PDF de ensayo");
  assertThatThrownBy(()->c.preparar(job,pdf,"0".repeat(64))).hasMessageContaining("PDF cambió");
  Files.writeString(temp.resolve("impresion").resolve(job.toString()).resolve("cola.json"),"{\"id\":1,\"token\":\""+UUID.randomUUID()+"\",\"fase\":\"ENVIADO\"}");
  assertThatThrownBy(()->c.recibo(job)).hasMessageContaining("Identidad");
 }
 @ParameterizedTest @ValueSource(strings={"ENVIANDO","EN_COLA","DESCONOCIDO"})
 void caidaSinReciboNuncaReenviaNiDaPorImpreso(String phase)throws Exception{
  var local=mock(ColaLocal.class);var service=mock(ImpresionLocalService.class);var production=mock(ProduccionService.class);
  var real=new ColaLocal("/bin/true",temp.toString(),"");UUID installation=real.instalacion(),code=UUID.randomUUID();
  var job=new ImpresionLocalService.Pendiente(1,code,installation,"q","usb:equipo",new ColaLocal.Opciones(1,false,false,"a4",3),phase,null,false);
  when(local.instalacion()).thenReturn(installation);when(local.bloquear(code)).thenAnswer(i->real.bloquear(code));when(local.recibo(code)).thenReturn(Optional.empty());when(service.actual(1)).thenReturn(job);
  try(var closer=new WorkerClose(new ImpresionLocalWorker(local,service,production))){closer.worker.procesar(job);}
  verify(local,never()).enviar(anyString(),any(),any());verify(production,never()).finalizarEnvioLocal(anyLong(),anyString(),any(),anyString());
  verify(service).registrar(eq(1L),eq("DESCONOCIDO"),isNull(),contains("No se recibió"));
 }
 @ParameterizedTest @ValueSource(strings={"DESCONOCIDO","FINALIZADO_COLA","ATENCION","CANCELADO"})
 void evidenciaDelSistemaDeterminaElResultado(String state)throws Exception{
  var local=mock(ColaLocal.class);var service=mock(ImpresionLocalService.class);var production=mock(ProduccionService.class);
  var real=new ColaLocal("/bin/true",temp.toString(),"");UUID installation=real.instalacion(),code=UUID.randomUUID();
  var job=new ImpresionLocalService.Pendiente(1,code,installation,"q","usb:equipo",new ColaLocal.Opciones(1,false,false,"a4",3),"EN_COLA",7,false);
  when(local.instalacion()).thenReturn(installation);when(local.bloquear(code)).thenAnswer(i->real.bloquear(code));when(service.actual(1)).thenReturn(job);when(local.estado("q",7,code,false)).thenReturn(state);when(local.recibo(code)).thenReturn(Optional.of(new ColaLocal.Recibo(7,code,"ENVIADO")));
  try(var closer=new WorkerClose(new ImpresionLocalWorker(local,service,production))){closer.worker.procesar(job);}
  verify(local,never()).enviar(anyString(),any(),any());
  if(Set.of("FINALIZADO_COLA","CANCELADO").contains(state))verify(production).finalizarEnvioLocal(eq(1L),eq(state),eq(7),anyString());
  else{verify(production,never()).finalizarEnvioLocal(anyLong(),anyString(),any(),anyString());verify(service).registrar(eq(1L),eq(state),eq(7),anyString());}
 }
 private record WorkerClose(ImpresionLocalWorker worker)implements AutoCloseable{public void close(){worker.cerrar();}}
 @Test void colaTerminadaSinDocumentoEnviadoCompletoRequiereVerificacion()throws Exception{
  var local=mock(ColaLocal.class);var service=mock(ImpresionLocalService.class);var production=mock(ProduccionService.class);
  var real=new ColaLocal("/bin/true",temp.toString(),"");UUID installation=real.instalacion(),code=UUID.randomUUID();
  var job=new ImpresionLocalService.Pendiente(1,code,installation,"q","destino",new ColaLocal.Opciones(1,false,false,"a4",3),"EN_COLA",7,false);
  when(local.instalacion()).thenReturn(installation);when(local.bloquear(code)).thenAnswer(i->real.bloquear(code));when(service.actual(1)).thenReturn(job);
  when(local.estado("q",7,code,false)).thenReturn("FINALIZADO_COLA");when(local.recibo(code)).thenReturn(Optional.of(new ColaLocal.Recibo(7,code,"CREADO")));
  try(var closer=new WorkerClose(new ImpresionLocalWorker(local,service,production))){closer.worker.procesar(job);}
  verify(production,never()).finalizarEnvioLocal(anyLong(),anyString(),any(),anyString());
  verify(service).registrar(eq(1L),eq("DESCONOCIDO"),eq(7),contains("envío completo"));
 }
}
