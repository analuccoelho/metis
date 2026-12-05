import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import { accountHash, accountScreen } from '../src/main/resources/web/conta/routes.mjs';

test('links públicos abrem uma tela existente da conta', async () => {
  const homepage = await readFile(new URL('../src/main/resources/web/site/index.html', import.meta.url), 'utf8');
  const account = await readFile(new URL('../src/main/resources/web/conta/index.html', import.meta.url), 'utf8');
  const targets = [...homepage.matchAll(/href="\/conta(#[a-z]+)"/g)].map(match => match[1]);
  assert.match(homepage, /href="\/abrir-conta"/);
  assert.ok(targets.includes('#passaporte'));
  for (const target of targets) {
    const screen = accountScreen(target);
    assert.equal(accountHash(screen), target);
    assert.match(account, new RegExp(`<section[^>]*id="${screen}"`));
  }
});

test('fallback da conta e URLs reutilizáveis', () => {
  for (const [screen, hash] of [['account', '#extrato'], ['cards', '#cartoes'], ['profile', '#cadastro']]) {
    assert.equal(accountHash(screen), hash);
    assert.equal(accountScreen(hash), screen);
  }
  assert.equal(accountScreen(''), 'home');
  assert.equal(accountScreen('#inexistente'), 'home');
  assert.equal(accountHash('toString'), '');
});


test('catálogo tem todos os destinos, IDs únicos e busca sem depender de acentos', async () => {
  const { menus, topics, searchTopics } = await import('../src/main/resources/web/site/catalog.mjs');
  assert.deepEqual(menus.map(menu => menu.title), ['Para você', 'Passaporte financeiro', 'Ajuda']);
  assert.deepEqual(menus[0].groups.map(group => group.title), ['Conheça nossos serviços', 'Resolva', 'Outros perfis']);
  assert.equal(new Set(topics.map(topic => topic.id)).size, topics.length);
  assert.ok(searchTopics('credito financiamento').some(topic => topic.id === 'credito'));
  assert.ok(searchTopics('agencias').some(topic => topic.id === 'agencias'));
  assert.ok(searchTopics('fatura').some(topic => topic.id === 'fatura'));
  assert.deepEqual(searchTopics('    '), []);
  for (const { link } of topics) {
    if (link?.[0].startsWith('/conta#')) {
      const hash = new URL(link[0], 'http://localhost').hash;
      assert.equal(accountHash(accountScreen(hash)), hash);
    }
  }
});
