package com.framenote.gateway;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Documenta el gateway. Los endpoints de cada microservicio no se copian aquí: su especificación se expone en
 * /docs/{servicio}/v3/api-docs y Swagger UI la muestra con un selector (springdoc.swagger-ui.urls).
 */
@Configuration
public class GatewayDocs {
    @Bean
    OpenAPI gatewayOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("FrameNote · API Gateway")
                        .version("2.0.0")
                        .description("Punto de entrada único con autenticación JWT centralizada. Valida firma HS256, "
                                + "expiración y emisor antes de enrutar /api/** hacia cada microservicio e inyecta "
                                + "X-Account-Id. Las rutas /internal/** nunca se exponen."))
                .addSecurityItem(new SecurityRequirement().addList("bearer-jwt"))
                .components(new Components().addSecuritySchemes("bearer-jwt",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }
}
