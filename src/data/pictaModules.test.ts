import test from 'node:test';
import assert from 'node:assert/strict';
import { PICTA_MODULES, filterPictaModules } from './pictaModules';

test('filterPictaModules filters by category and search query', () => {
  const all = filterPictaModules(PICTA_MODULES, 'Todas', '');
  assert.equal(all.length, PICTA_MODULES.length);

  const moderation = filterPictaModules(PICTA_MODULES, 'Interacciones', 'comentario');
  assert.equal(moderation.length, 1);
  assert.equal(moderation[0].id, 'comentarios');

  const empty = filterPictaModules(PICTA_MODULES, 'General', 'inexistente');
  assert.equal(empty.length, 0);
});
