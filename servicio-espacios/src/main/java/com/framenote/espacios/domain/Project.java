package com.framenote.espacios.domain;

import com.framenote.common.domain.RuleViolationException;
import com.framenote.common.domain.Texts;
import java.time.Instant;
import java.time.LocalDate;

/** Proyecto audiovisual: agrupa videos, equipo y flujo de aprobación. */
public class Project {
    public static final int MAX_DESCRIPTION_LENGTH = 1000;

    public String id = java.util.UUID.randomUUID().toString();
    public String workspaceId;
    public String name;
    /** Cliente o destinatario de la entrega (opcional). */
    public String client;
    public String description;
    /** Fecha comprometida de entrega (opcional). */
    public LocalDate dueDate;
    public String status;
    public Instant createdAt = Instant.now();

    public Project() {}

    /** Aplica los datos editables validándolos. La fecha de entrega no puede quedar en el pasado. */
    public void describe(String name, String client, String description, LocalDate dueDate, LocalDate today) {
        this.name = Texts.validName(name, "Nombre del proyecto");
        this.client = client == null || client.isBlank() ? null : Texts.validName(client, "Cliente");
        if (description != null && description.strip().length() > MAX_DESCRIPTION_LENGTH)
            throw new RuleViolationException("La descripción admite hasta " + MAX_DESCRIPTION_LENGTH + " caracteres");
        this.description = description == null || description.isBlank() ? null : description.strip();
        if (dueDate != null && !dueDate.equals(this.dueDate) && dueDate.isBefore(today))
            throw new RuleViolationException("La fecha de entrega no puede estar en el pasado");
        this.dueDate = dueDate;
    }

    /** Vencido: tiene fecha, ya pasó y el proyecto todavía no se aprobó. */
    public boolean overdue(LocalDate today) {
        return dueDate != null && dueDate.isBefore(today) && !"APPROVED".equals(status) && !"ARCHIVED".equals(status);
    }
}
