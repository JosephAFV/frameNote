package com.framenote.identidad.application.port;

/** Acepta una invitación a un proyecto en nombre de la cuenta que acaba de entrar. */
public interface InvitationAcceptor {
    /** @return identificador del proyecto al que se unió la cuenta */
    String accept(String invitationToken, String accountId);
}
