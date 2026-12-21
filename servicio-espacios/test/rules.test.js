const test = require('node:test');
const assert = require('node:assert/strict');
const {
  PLANS,
  validQuota,
  validFileSize,
  validApproval,
  validProjectTransition,
} = require('../dist/domain/rules');

test('validQuota bloquea cuando se excede el espacio disponible', () => {
  assert.doesNotThrow(() => validQuota(100, 0, 50, 200));
  assert.throws(() => validQuota(150, 0, 60, 200));
});

test('validFileSize respeta máximo por plan', () => {
  assert.doesNotThrow(() => validFileSize(10 * 1024 * 1024, PLANS.FREE));
  assert.throws(() => validFileSize(300 * 1024 * 1024, PLANS.FREE));
});

test('validApproval impide aprobar si hay observaciones abiertas', () => {
  assert.doesNotThrow(() => validApproval(0));
  assert.throws(() => validApproval(2));
});

test('validProjectTransition exige versión disponible para enviar a revisión', () => {
  assert.doesNotThrow(() => validProjectTransition('EDITING', 'IN_REVIEW', 'EDITOR', true));
  assert.throws(() => validProjectTransition('EDITING', 'IN_REVIEW', 'EDITOR', false));
  assert.throws(() => validProjectTransition('IN_REVIEW', 'APPROVED', 'EDITOR', true));
});

test('acceptInvitation rechaza a una cuenta con otro correo', async () => {
  const { EspaciosService } = require('../dist/application/espacios.service');
  const queries = [];
  const invitation = { id: 'i1', project_id: 'p1', email: 'ana@x.com', role: 'EDITOR', expires_at: new Date(Date.now() + 60000) };
  const db = { pool: { query: async (sql) => { queries.push(sql); return { rows: [invitation] }; } } };
  const service = new EspaciosService(db, { accountByEmail: async () => ({ id: 'ana' }) });
  await assert.rejects(service.acceptInvitation('token', 'otra-cuenta'), (err) => err.getStatus() === 403);
  assert.ok(queries.every((sql) => sql.startsWith('SELECT')));
});
