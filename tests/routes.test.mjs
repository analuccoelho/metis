import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import { accountHash, accountScreen } from '../src/main/resources/web/conta/routes.mjs';

test('links públicos abrem uma tela existente da conta', async () => {
  const homepage = await readFile(new URL('../src/main/resources/web/site/index.html', import.meta.url), 'utf8');
  const account = await readFile(new URL('../src/main/resources/web/conta/index.html', import.meta.url), 'utf8');
  const targets = [...homepage.matchAll(/href="\/conta(#[a-z]+)"/g)].map(match => match[1]);
  assert.ok(targets.includes('#cadastro'));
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
