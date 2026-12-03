import assert from 'node:assert/strict';
import test from 'node:test';

import { formatAiReply, startNotifyServer } from './index.js';
import { once } from 'node:events';

test('el puente no ofrece envío a contactos ni acepta destinatarios de alertas', async () => {
  const server = startNotifyServer(0);
  await once(server, 'listening');
  try {
    const base = `http://127.0.0.1:${server.address().port}`;
    const send = (path, body) => fetch(base + path, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    });
    assert.equal((await send('/send-contact', { contact: 'tercero', message: 'test' })).status, 404);
    for (const field of ['phone', 'contact', 'jid', 'target']) {
      assert.equal((await send('/notify', { [field]: 'tercero', message: 'test' })).status, 403);
    }
  } finally {
    server.closeAllConnections();
    await new Promise((resolve) => server.close(resolve));
  }
});

test('adapta Markdown a un mensaje presentable de WhatsApp', () => {
  const input = [
    '### 🌐 **2026 Lab Redes B**',
    '* **⚠️ Vencida recientemente:** Subir Laboratorio',
    '- **📢 Anuncio:** Recordatorio',
    '',
    '[Abrir Classroom](https://classroom.google.com/)',
  ].join('\n');
  assert.equal(
    formatAiReply(input),
    '>_ *🌐 2026 Lab Redes B*\n• *⚠️ Vencida recientemente:* Subir Laboratorio\n• *📢 Anuncio:* Recordatorio\n\nAbrir Classroom: https://classroom.google.com/',
  );
});

test('conserva intactos los fragmentos de código', () => {
  assert.equal(
    formatAiReply('## Ejemplo\n`const title = "##";`\n**Listo**'),
    '>_ *Ejemplo*\n`const title = "##";`\n*Listo*',
  );
});
