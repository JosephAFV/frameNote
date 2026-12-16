package com.framenote.common.tx;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.transaction.interceptor.*;

/**
 * Límite transaccional declarado desde el borde: cada método público de un caso de uso
 * (clases *Service del paquete application de cada microservicio) se ejecuta en una transacción, sin que la capa de
 * aplicación importe anotaciones de Spring.
 */
@Configuration(proxyBeanMethods = false)
@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
public class TransactionConfig {

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    static Advisor useCaseTransactions(org.springframework.beans.factory.BeanFactory beanFactory) {
        StaticMethodMatcherPointcut pointcut = new StaticMethodMatcherPointcut() {
            @Override
            public boolean matches(Method method, Class<?> targetClass) {
                return Modifier.isPublic(method.getModifiers())
                        && method.getDeclaringClass() != Object.class
                        && isUseCasePackage(method.getDeclaringClass().getPackageName())
                        && method.getDeclaringClass().getSimpleName().endsWith("Service");
            }
        };
        RuleBasedTransactionAttribute attribute = new RuleBasedTransactionAttribute();
        attribute.setRollbackRules(List.of(new RollbackRuleAttribute(Exception.class)));
        MatchAlwaysTransactionAttributeSource source = new MatchAlwaysTransactionAttributeSource();
        source.setTransactionAttribute(attribute);
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionAttributeSource(source);
        // Sin gestor explícito: se usa el TransactionManager del contexto (JPA) al primer uso.
        interceptor.setBeanFactory(beanFactory);
        return new DefaultPointcutAdvisor(pointcut, interceptor);
    }

    /** Paquete de casos de uso de un microservicio: com.framenote.<servicio>.application */
    static boolean isUseCasePackage(String name) {
        return name.startsWith("com.framenote.") && name.endsWith(".application");
    }
}
