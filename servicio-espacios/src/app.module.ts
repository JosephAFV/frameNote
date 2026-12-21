import { Module } from '@nestjs/common';
import { DbService } from './infrastructure/db.service';
import { InternalClientsService } from './infrastructure/clients.service';
import { EspaciosService } from './application/espacios.service';
import { EspaciosController } from './api/espacios.controller';

@Module({
  controllers: [EspaciosController],
  providers: [DbService, InternalClientsService, EspaciosService],
})
export class AppModule {}
