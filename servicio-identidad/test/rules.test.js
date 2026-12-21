const test = require('node:test');
const assert = require('node:assert/strict');
const { normalizeEmail, validName, validPassword, parseCookie } = require('../dist/domain/rules');

test('normalizeEmail normaliza y valida correos', () => {
  assert.equal(normalizeEmail('  User@FrameNote.DEV '), 'user@framenote.dev');
  assert.throws(() => normalizeEmail('invalido'));
});

test('validPassword exige mínimo 8 caracteres', () => {
  assert.doesNotThrow(() => validPassword('secreta123'));
  assert.throws(() => validPassword('1234567'));
});

test('validName rechaza vacíos', () => {
  assert.equal(validName('  Joseph  '), 'Joseph');
  assert.throws(() => validName('   '));
});

test('parseCookie extrae fn_refresh correctamente', () => {
  assert.equal(parseCookie('a=1; fn_refresh=abc123; b=2', 'fn_refresh'), 'abc123');
  assert.equal(parseCookie(undefined, 'fn_refresh'), null);
});
