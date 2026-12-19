package com.framenote.espacios.config;

import com.framenote.common.internal.AccountDirectory;
import com.framenote.common.internal.Notifier;
import com.framenote.espacios.application.*;
import com.framenote.espacios.application.port.*;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Raíz de composición del servicio de espacios. */
@Configuration
@EnableConfigurationProperties(EspaciosProperties.class)
public class ApplicationConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ApplicationSettings applicationSettings(EspaciosProperties p) {
        return new ApplicationSettings(p.appUrl(), p.invitationTtl());
    }

    @Bean
    WorkspaceService workspaceService(WorkspaceStore w, MembershipStore m, ProjectStore p, ProjectMemberStore pm) {
        return new WorkspaceService(w, m, p, pm);
    }

    @Bean
    AuditService auditService(WorkspaceService access, AuditLogStore logs, AccountDirectory directory) {
        return new AuditService(access, logs, directory);
    }

    @Bean
    ProjectService projectService(WorkspaceService access, WorkspaceStore spaces, ProjectStore projects,
                                  ProjectMemberStore members, MembershipStore memberships, InvitationStore invitations,
                                  VideoCatalog videos, ReviewStatus reviews, AuditLogStore audit, Notifier notifier,
                                  AccountDirectory directory, ApplicationSettings settings, Clock clock) {
        return new ProjectService(access, spaces, projects, members, memberships, invitations, videos, reviews, audit,
                notifier, directory, settings, clock);
    }

    @Bean
    ContentDeletionService contentDeletionService(WorkspaceService access, ProjectStore projects, VideoCatalog videos,
                                                  AuditService audit) {
        return new ContentDeletionService(access, projects, videos, audit);
    }

    @Bean
    StorageService storageService(WorkspaceService access, WorkspaceStore workspaces, ProjectStore projects) {
        return new StorageService(access, workspaces, projects);
    }

    @Bean
    PlanService planService(WorkspaceStore workspaces, PlanExtensionStore extensions, Notifier notifier,
                            AccountDirectory directory, ApplicationSettings settings, Clock clock) {
        return new PlanService(workspaces, extensions, notifier, directory, settings, clock);
    }
}
