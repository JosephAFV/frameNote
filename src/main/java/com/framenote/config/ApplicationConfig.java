package com.framenote.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.framenote.application.*;
import com.framenote.application.port.*;
import com.framenote.infrastructure.mail.EmailSenders;
import com.framenote.infrastructure.payments.PayPalPaymentGateway;
import com.framenote.infrastructure.payments.SimulatedPaymentGateway;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Raíz de composición. Aquí se conectan los casos de uso (que no conocen Spring) con los adaptadores
 * de infraestructura. Es el único lugar que conoce a la vez la aplicación y la tecnología.
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(FrameNoteProperties.class)
public class ApplicationConfig {
    private static final Logger log = LoggerFactory.getLogger(ApplicationConfig.class);

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ApplicationSettings applicationSettings(FrameNoteProperties p) {
        return new ApplicationSettings(p.appUrl(), p.session().refreshTtl(), p.passwordResetTtl(), p.invitationTtl(),
                p.media().linkTtl());
    }

    @Bean
    EmailSender emailSender(ObjectProvider<JavaMailSender> mailer, FrameNoteProperties p,
                            org.springframework.core.env.Environment env) {
        String host = env.getProperty("spring.mail.host");
        JavaMailSender sender = mailer.getIfAvailable();
        if (host != null && !host.isBlank() && sender != null) {
            log.info("Correo: SMTP {}", host);
            return EmailSenders.smtp(sender, p.mail().from());
        }
        log.warn("Correo: SMTP_HOST no configurado; los correos se mostrarán en el log");
        return EmailSenders.logging();
    }

    @Bean
    PaymentGateway paymentGateway(FrameNoteProperties p, ObjectMapper json) {
        FrameNoteProperties.Payments payments = p.payments();
        if ("paypal".equalsIgnoreCase(payments.provider())) {
            if (!payments.paypal().configured())
                throw new IllegalStateException("PAYMENTS_PROVIDER=paypal requiere PAYPAL_CLIENT_ID y PAYPAL_CLIENT_SECRET");
            log.info("Pagos: PayPal ({})", payments.paypal().mode());
            return new PayPalPaymentGateway(payments.paypal(), json);
        }
        log.warn("Pagos: pasarela SIMULADA (sin cobros reales). Usa PAYMENTS_PROVIDER=paypal para cobrar.");
        return new SimulatedPaymentGateway();
    }

    // ---- Casos de uso ----

    @Bean
    WorkspaceService workspaceService(WorkspaceStore w, MembershipStore m, ProjectStore p, ProjectMemberStore pm) {
        return new WorkspaceService(w, m, p, pm);
    }

    @Bean
    AccountService accountService(AccountStore accounts, PasswordHasher hasher) {
        return new AccountService(accounts, hasher);
    }

    @Bean
    NotificationService notificationService(NotificationStore notifications) {
        return new NotificationService(notifications);
    }

    @Bean
    AuthService authService(AccountStore accounts, WorkspaceStore workspaces, MembershipStore memberships,
                            RefreshTokenStore refresh, OneTimeTokenStore oneTime, PasswordHasher hasher,
                            AccessTokenIssuer issuer, ExternalIdentityVerifier google, EmailSender email,
                            TransactionEvents tx, ApplicationSettings settings, Clock clock) {
        return new AuthService(accounts, workspaces, memberships, refresh, oneTime, hasher, issuer, google, email, tx,
                settings, clock);
    }

    @Bean
    ProjectService projectService(WorkspaceService access, WorkspaceStore spaces, ProjectStore projects,
                                  ProjectMemberStore members, MembershipStore memberships, AccountStore accounts,
                                  InvitationStore invitations, VideoVersionStore versions, AuditLogStore audit,
                                  NotificationService notifications, AccountService directory, EmailSender email,
                                  TransactionEvents tx, ApplicationSettings settings, Clock clock) {
        return new ProjectService(access, spaces, projects, members, memberships, accounts, invitations, versions,
                audit, notifications, directory, email, tx, settings, clock);
    }

    @Bean
    VideoService videoService(WorkspaceService access, VideoStore videos, VideoVersionStore versions,
                              WorkspaceStore workspaces, AuditLogStore audit, MediaStorage storage,
                              MediaInspector inspector, MediaUrlSigner signer, TransactionEvents tx,
                              ApplicationSettings settings, Clock clock) {
        return new VideoService(access, videos, versions, workspaces, audit, storage, inspector, signer, tx, settings, clock);
    }

    @Bean
    FeedbackService feedbackService(WorkspaceService access, VideoService videos, AnnotationStore annotations,
                                    CommentStore comments, VideoStore videoStore, AuditLogStore logs,
                                    NotificationService notifications, AccountService directory, GeometryPolicy geometry) {
        return new FeedbackService(access, videos, annotations, comments, videoStore, logs, notifications, directory, geometry);
    }

    @Bean
    BillingService billingService(WorkspaceService access, WorkspaceStore workspaces, PaymentStore payments,
                                  AccountStore accounts, PaymentGateway gateway, NotificationService notifications,
                                  EmailSender email, TransactionEvents tx, ApplicationSettings settings, Clock clock) {
        return new BillingService(access, workspaces, payments, accounts, gateway, notifications, email, tx, settings, clock);
    }

    @Bean
    ContentDeletionService contentDeletionService(WorkspaceService access, ProjectStore projects, VideoStore videos,
                                                  VideoVersionStore versions, AuditLogStore audit) {
        return new ContentDeletionService(access, projects, videos, versions, audit);
    }

    @Bean
    MediaCleanupService mediaCleanupService(VideoVersionStore versions, VideoStore videos, ProjectStore projects,
                                            WorkspaceStore spaces, MediaStorage storage) {
        return new MediaCleanupService(versions, videos, projects, spaces, storage);
    }
}
