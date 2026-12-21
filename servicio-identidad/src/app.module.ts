import { Module } from '@nestjs/common';
import { DbService } from './infrastructure/db.service';
import { InternalClientsService } from './infrastructure/clients.service';
import { IdentityService } from './application/identity.service';
import { IdentityController } from './api/identity.controller';

@Module({
  controllers: [IdentityController],
  providers: [DbService, InternalClientsService, IdentityService],
})
export class AppModule {}
