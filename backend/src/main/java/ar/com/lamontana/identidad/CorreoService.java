//#region ENCABEZADO · CorreoService.java
/*
 * ========================================================================
 * ARCHIVO: CorreoService.java
 * ========================================================================
 * FUNCIÓN
 * Envía códigos de verificación por SMTP usando el remitente configurado y transforma fallos de
 * envío en una excepción controlada.
 *
 * ------------------------------------------------------------------------
 * CONSTRUCTORES DECLARADOS
 * - [public] CorreoService(JavaMailSender sender, String remitente)
 * - [public] CorreoNoDisponible :: CorreoNoDisponible()
 *
 * ------------------------------------------------------------------------
 * MÉTODOS DECLARADOS
 * Incluye métodos privados, sobrecargas y métodos de tipos internos; los accesores generados
 * automáticamente no se enumeran.
 * - [public] void enviarCodigo(String destino, String asunto, String token)
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - CorreoService (clase).
 * - CorreoService.CorreoNoDisponible (clase).
 * ========================================================================
 */
//#endregion

package ar.com.lamontana.identidad;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class CorreoService {
    private final JavaMailSender sender;
    private final String remitente;
    private final String host;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    public CorreoService(JavaMailSender sender, @Value("${lamontana.correo.remitente}") String remitente,
            @Value("${spring.mail.host:}") String host, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.host=host;
        this.jdbc=jdbc;
        this.sender=sender; this.remitente=remitente;
    }
    public void enviarCodigo(String destino, String asunto, String token) {
        var mensaje=new SimpleMailMessage();
        mensaje.setFrom(remitente); mensaje.setTo(destino); mensaje.setSubject("La Montaña · "+asunto);
        mensaje.setText(asunto+"\n\nCódigo de un solo uso:\n"+token+"\n\nCopialo en el formulario de La Montaña. Vence en 15 minutos.\nSi no solicitaste esta operación, ignorá este mensaje.");
        enviar(destino,mensaje);
    }
    public void enviarAviso(String destino,String asunto,String texto){
        var mensaje=new SimpleMailMessage();mensaje.setFrom(remitente);mensaje.setTo(destino);
        mensaje.setSubject("La Montaña · "+asunto);mensaje.setText(texto);
        enviar(destino,mensaje);
    }
    public boolean configurado() {
        return !host.isBlank() && !"smtp-sin-configurar.invalid".equalsIgnoreCase(host.strip());
    }
    private void enviar(String destino,SimpleMailMessage mensaje) {
        if (!configurado()) throw new CorreoNoDisponible(true);
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM lamontana.usuario WHERE lower(correo)=lower(?) AND correo_local)",Boolean.class,destino)))
            throw new CorreoNoDisponible();
        try { sender.send(mensaje); }
        catch (MailException ex) { throw new CorreoNoDisponible(); }
    }
    public static class CorreoNoDisponible extends RuntimeException {
        final boolean sinConfigurar;
        public CorreoNoDisponible() { this(false); }
        CorreoNoDisponible(boolean sinConfigurar) {
            super(sinConfigurar?"El correo de la imprenta todavía no está configurado.":"No pudimos enviar el correo con la configuración actual.");
            this.sinConfigurar=sinConfigurar;
        }
    }
}
