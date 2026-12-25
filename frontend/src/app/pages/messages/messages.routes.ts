import { Routes } from '@angular/router';
import { Conversation } from './conversation';
import { Messages, NoChat } from './messages';

export const MESSAGES_ROUTES: Routes = [
  {
    path: '',
    component: Messages,
    children: [
      { path: '', pathMatch: 'full', component: NoChat },
      // Alguien con quien aún no se ha hablado: el chat, vacío (ADR-313)
      { path: 'to/:username', component: Conversation },
      { path: ':id', component: Conversation },
    ],
  },
];
