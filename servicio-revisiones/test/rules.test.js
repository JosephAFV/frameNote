const test = require('node:test');
const assert = require('node:assert/strict');
const {
  validTimestamp,
  validCoordinates,
  validFeedbackTransition,
  validateGeometryJson,
} = require('../dist/domain/rules');

test('validTimestamp acepta instantes dentro de la duración y rechaza fuera de rango', () => {
  assert.doesNotThrow(() => validTimestamp(1500, 10000));
  assert.throws(() => validTimestamp(-1, 10000));
  assert.throws(() => validTimestamp(10000, 10000));
});

test('validCoordinates exige par completo entre 0 y 1', () => {
  assert.doesNotThrow(() => validCoordinates(0.25, 0.75));
  assert.doesNotThrow(() => validCoordinates(null, null));
  assert.throws(() => validCoordinates(0.5, null));
  assert.throws(() => validCoordinates(1.5, 0.2));
});

test('validFeedbackTransition respeta el ciclo de vida', () => {
  assert.doesNotThrow(() => validFeedbackTransition('PENDING', 'RESOLVED'));
  assert.doesNotThrow(() => validFeedbackTransition('RESOLVED', 'REOPENED'));
  assert.throws(() => validFeedbackTransition('RESOLVED', 'IN_PROGRESS'));
});

test('validateGeometryJson valida trazos normalizados y colores hex', () => {
  assert.doesNotThrow(() =>
    validateGeometryJson(JSON.stringify({ paths: [[[0.1, 0.2], [0.5, 0.6]]], colors: ['#ff00aa'] })),
  );
  assert.throws(() => validateGeometryJson(JSON.stringify({ paths: [[[1.5, 0.2], [0.5, 0.6]]] })));
});
