package com.framenote.gateway;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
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
        return new OpenAPI().info(new Info()
                .title("FrameNote · API Gateway")
                .version("2.0.0")
                .description("Punto de entrada único. Enruta /api/** hacia identidad, espacios, videos, revisiones, "
                        + "pagos y notificaciones. Las rutas /internal/** de los servicios nunca se exponen."));
    }
}
