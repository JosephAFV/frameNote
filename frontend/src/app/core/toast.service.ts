import { Injectable, signal } from '@angular/core';

export interface ToastMessage {
  id: number;
  text: string;
  kind: 'info' | 'success' | 'error';
}

@Injectable({ providedIn: 'root' })
export class ToastService {
  readonly items = signal<ToastMessage[]>([]);
  private seq = 1;

  show(text: string, kind: 'info' | 'success' | 'error' = 'info'): void {
    const id = this.seq++;
    this.items.update(list => [...list, { id, text, kind }]);
    setTimeout(() => {
      this.items.update(list => list.filter(t => t.id !== id));
    }, 4200);
  }
}
