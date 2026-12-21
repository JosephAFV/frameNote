import 'reflect-metadata';
import { NestFactory } from '@nestjs/core';
import { ArgumentsHost, Catch, ExceptionFilter, HttpException, HttpStatus } from '@nestjs/common';
import { AppModule } from './app.module';

@Catch()
class ApiExceptionFilter implements ExceptionFilter {
  catch(exception: unknown, host: ArgumentsHost) {
    const res = host.switchToHttp().getResponse();
    if (exception instanceof HttpException) {
      const status = exception.getStatus();
      const body = exception.getResponse();
      if (typeof body === 'object' && body !== null && 'error' in body) {
        return res.status(status).json(body);
      }
      const message = typeof body === 'string' ? body : (body as any)?.message || 'Error en la solicitud';
      return res.status(status).json({ error: Array.isArray(message) ? message.join(', ') : message });
    }
    console.error('[servicio-revisiones] error:', exception);
    return res.status(HttpStatus.INTERNAL_SERVER_ERROR).json({ error: 'Error interno del servicio de revisiones' });
  }
}

async function bootstrap() {
  const app = await NestFactory.create(AppModule, { logger: ['error', 'warn', 'log'] });
  app.useGlobalFilters(new ApiExceptionFilter());
  const port = Number(process.env.PORT || 8084);
  await app.listen(port, '0.0.0.0');
  console.log(`servicio-revisiones (NestJS) escuchando en :${port}`);
}

bootstrap();
