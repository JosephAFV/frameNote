import { Module } from '@nestjs/common';
import { DbService } from './infrastructure/db.service';
import { InternalClientsService } from './infrastructure/clients.service';
import { FeedbackService } from './application/feedback.service';
import { FeedbackController } from './api/feedback.controller';

@Module({
  controllers: [FeedbackController],
  providers: [DbService, InternalClientsService, FeedbackService],
})
export class AppModule {}
