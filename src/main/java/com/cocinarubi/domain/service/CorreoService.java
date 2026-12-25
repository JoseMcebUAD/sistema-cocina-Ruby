package com.cocinarubi.domain.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * Envía correos transaccionales (reset de contraseña).
 * Capa: Service — infraestructura de email.
 */
@Service
public class CorreoService {

    private final JavaMailSender mailSender;
    private final String remitente;

    public CorreoService(JavaMailSender mailSender,
                         @Value("${spring.mail.username}") String remitente) {
        this.mailSender = mailSender;
        this.remitente = remitente;
    }

    /**
     * Envía el email con el link de reset de contraseña.
     * El link incluye el token plano como query param; en BD solo vive su hash.
     */
    public void enviarResetPassword(String correoDestino, String link) {
        SimpleMailMessage mensaje = new SimpleMailMessage();
        mensaje.setFrom(remitente);
        mensaje.setTo(correoDestino);
        mensaje.setSubject("Restablece tu contraseña — Cocina Rubí");
        mensaje.setText(
                "Hola,\n\n" +
                "Recibimos una solicitud para restablecer la contraseña de tu cuenta.\n\n" +
                "Haz clic en el siguiente link (válido por 1 hora):\n" +
                link + "\n\n" +
                "Si no solicitaste este cambio, ignora este correo.\n\n" +
                "Cocina Rubí"
        );
        mailSender.send(mensaje);
    }
}
