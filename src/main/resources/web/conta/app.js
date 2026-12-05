import { estimateCredit } from './credit.mjs';
import { setupProfile } from './profile.mjs';
import { accountHash, accountScreen } from './routes.mjs';

const $ = id => document.getElementById(id);
const brl = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
const money = cents => brl.format(cents / 100);
const categories = { sale: 'Venda', cost: 'Custo do negócio', draw: 'Retirada pessoal', transfer: 'Transferência própria' };
const sources = { BANK: 'Conta Métis simulada', IMPORTED: 'Histórico externo', DECLARED: 'Autodeclarado' };
const preferences = ['large-type', 'high-contrast', 'simple-mode'];
const storageKey = 'metis.demo.preferences.v1';
const meiSteps = [
  'Entender requisitos e atividades permitidas',
  'Consultar impactos em benefícios e obrigações',
  'Acessar o Portal do Empreendedor',
  'Obter CCMEI (quando formalizada)',
  'Planejar DAS e controle mensal',
];

let state;
let signedDocument;
let pendingPix;
let receiptId;
let manualId;
let operationInProgress = false;
let balanceHidden = false;
let creditEstimate;
let verificationRequest = 0;
let local = readPreferences();

function node(tag, text = '') {
  const element = document.createElement(tag);
  element.textContent = text;
  return element;
}

async function api(path, fields) {
  let response;
  try {
    response = await fetch(path, fields === undefined ? undefined : {
      method: 'POST',
      body: typeof fields === 'string' ? fields : new URLSearchParams(fields),
    });
  } catch {
    throw new Error('Sem conexão com o servidor Métis. Confira se ele está aberto e tente novamente.');
  }
  if (!response.ok) {
    const result = await response.json().catch(() => ({}));
    const failure = new Error(result.error || 'Operação indisponível. Tente novamente.');
    failure.status = response.status;
    throw failure;
  }
  return response.json();
}

function readPreferences() {
  const initial = { checks: meiSteps.map(() => false), cardBlocked: false, preferences: {} };
  try {
    const saved = JSON.parse(localStorage.getItem(storageKey) || localStorage.getItem('lastro.demo.v3'));
    if (Array.isArray(saved?.checks) && saved.checks.length === meiSteps.length) {
      return { checks: saved.checks.map(Boolean), cardBlocked: Boolean(saved.cardBlocked), preferences: saved.preferences || {} };
    }
  } catch {
    // Preferências indisponíveis: manter os padrões da demonstração.
  }
  return initial;
}

function savePreferences() {
  try {
    localStorage.setItem(storageKey, JSON.stringify(local));
  } catch {
    $('speech-status').textContent = 'O navegador não pôde salvar as preferências.';
  }
}

function showScreen(id, focus = true) {
  document.querySelectorAll('.screen').forEach(element => element.classList.toggle('active', element.id === id));
  document.querySelectorAll('nav [data-go]').forEach(button => {
    const current = button.dataset.go === id;
    button.classList.toggle('active', current);
    if (current) button.setAttribute('aria-current', 'page');
    else button.removeAttribute('aria-current');
  });
  if (focus) {
    window.scrollTo(0, 0);
    $(id).querySelector('h1')?.focus({ preventScroll: true });
    window.speechSynthesis?.cancel();
  }
}

function go(id) {
  const hash = accountHash(id);
  if (!hash) return;
  if (accountScreen(location.hash) !== id) history.pushState(null, '', hash);
  showScreen(id);
}

window.addEventListener('hashchange', () => showScreen(accountScreen(location.hash)));
document.querySelector('.skip').onclick = event => {
  event.preventDefault();
  $('principal').focus();
};

document.querySelectorAll('[data-go]').forEach(button => {
  button.onclick = () => {
    go(button.dataset.go);
    if (button.dataset.focus) $(button.dataset.focus).focus();
  };
});

function monthsFor(entries) {
  const periods = new Map();
  for (const entry of entries) {
    if (entry.voided) continue;
    const month = entry.date.slice(0, 7);
    if (!periods.has(month)) periods.set(month, { month, sale: 0, cost: 0, draw: 0 });
    if (entry.kind !== 'transfer') periods.get(month)[entry.kind] += entry.cents;
  }
  return [...periods.values()].sort((a, b) => a.month.localeCompare(b.month));
}

function averages(months) {
  const sum = key => months.reduce((total, month) => total + month[key], 0);
  const count = months.length;
  return count ? { sale: sum('sale') / count, cost: sum('cost') / count, draw: sum('draw') / count } : null;
}

function drawChart(months) {
  const chart = $('chart');
  chart.replaceChildren();
  chart.setAttribute('aria-label', months.map(month =>
    `${month.month}: vendas ${money(month.sale)}, custos e retiradas ${money(month.cost + month.draw)}`).join('. '));
  const max = Math.max(1, ...months.flatMap(month => [month.sale, month.cost + month.draw]));
  for (const month of months) {
    const column = node('div');
    column.className = 'month';
    const bars = node('div');
    bars.className = 'bars';
    for (const cents of [month.sale, month.cost + month.draw]) {
      const bar = node('i');
      bar.style.height = `${100 * cents / max}%`;
      bars.append(bar);
    }
    column.append(bars, node('span', month.month.slice(5) + '/' + month.month.slice(2, 4)));
    chart.append(column);
  }
}

function drawTransactions() {
  const table = $('transactions');
  table.replaceChildren();
  const rows = [...state.entries].reverse().sort((first, second) => second.date.localeCompare(first.date));
  if (!rows.length) {
    const row = node('tr');
    const cell = node('td', 'Nenhuma movimentação registrada no negócio.');
    cell.colSpan = 6;
    row.append(cell);
    table.append(row);
  }
  for (const entry of rows) {
    const row = node('tr');
    for (const value of [entry.date.split('-').reverse().join('/'), entry.desc, categories[entry.kind], sources[entry.source], money(entry.cents)]) {
      row.append(node('td', value));
    }
    const action = node('td', entry.voided ? 'Anulado' : '');
    if (entry.source === 'DECLARED' && !entry.voided) {
      const button = node('button', 'Anular');
      button.className = 'btn out';
      button.setAttribute('aria-label', `Anular registro: ${entry.desc}`);
      button.onclick = () => runAction('cash-status', async () => {
        updateState(await api('/api/demo/void', { id: entry.id }));
        $('cash-status').textContent = 'Registro anulado. A movimentação permanece no histórico.';
        $('cash-status').focus();
      });
      action.append(button);
    }
    row.append(action);
    table.append(row);
  }
}

function drawBank() {
  const balance = balanceHidden ? 'Saldo oculto' : money(state.balanceCents);
  $('bank-balance').textContent = balance;
  $('account-balance').textContent = balance;
  const ledger = $('bank-ledger');
  ledger.replaceChildren();
  const accountEntries = state.entries.filter(entry => entry.bankDelta).reverse();
  if (state.openingBalanceCents) {
    accountEntries.push({ date: state.referenceDate, desc: 'Saldo de abertura da versão anterior', bankDelta: state.openingBalanceCents });
  }
  if (!accountEntries.length) ledger.append(node('p', 'Você ainda não tem movimentações na conta Métis.'));
  for (const entry of accountEntries) {
    const row = node('div');
    row.className = 'ledger-row';
    const date = entry.date.split('-').reverse().join('/');
    const sign = entry.bankDelta < 0 ? '−' : '+';
    row.append(node('span', `${date} · ${entry.desc}`), node('strong', sign + money(Math.abs(entry.bankDelta))));
    ledger.append(row);
  }
}

function closedAverages() {
  return averages(monthsFor(state.entries).filter(month => month.month < state.referenceDate.slice(0, 7)));
}

function updateState(updated) {
  state = updated;
  $('credit-review').hidden = true;
  const average = closedAverages();
  for (const prefix of ['home', 'cash']) {
    $(prefix + '-income').textContent = average ? money(average.sale) : 'Sem histórico';
    $(prefix + '-net').textContent = average ? money(average.sale - average.cost - average.draw) : 'Sem histórico';
  }
  $('cash-cost').textContent = average ? money(average.cost + average.draw) : 'Sem histórico';
  drawBank();
  drawChart(monthsFor(state.entries));
  drawTransactions();
  updateDuplicateWarning();
  drawCredit(average);
}

async function runAction(statusId, action) {
  if (operationInProgress) return false;
  operationInProgress = true;
  try {
    await action();
    return true;
  } catch (failure) {
    $(statusId).textContent = failure.message;
    return false;
  } finally {
    operationInProgress = false;
  }
}

function amountFrom(input) {
  if (!input.value || !input.checkValidity()) return 0;
  const cents = Math.round(Number(input.value) * 100);
  return Number.isSafeInteger(cents) && cents > 0 ? cents : 0;
}

$('hide-balance').onclick = () => {
  if (!state) return;
  balanceHidden = !balanceHidden;
  $('hide-balance').setAttribute('aria-pressed', balanceHidden);
  $('hide-balance').textContent = balanceHidden ? 'Mostrar saldo' : 'Ocultar saldo';
  drawBank();
};

function updateDuplicateWarning() {
  const cents = amountFrom($('amount'));
  const date = $('date').value;
  const matches = $('kind').value === 'sale' && state?.entries.some(entry =>
    entry.source === 'BANK' && entry.kind === 'sale' && entry.date === date && entry.cents === cents);
  $('distinct-sale-field').hidden = !matches;
  if (!matches) $('distinct-sale').checked = false;
}

$('txform').oninput = event => {
  manualId = undefined;
  if (event.target !== $('distinct-sale')) $('distinct-sale').checked = false;
  updateDuplicateWarning();
};
$('txform').onsubmit = event => {
  event.preventDefault();
  const cents = amountFrom($('amount'));
  if (!state || !cents) return;
  manualId ??= crypto.randomUUID();
  runAction('cash-status', async () => {
    const updated = await api('/api/demo/manual', {
      id: manualId, cents, date: $('date').value, description: $('desc').value, kind: $('kind').value,
      distinctSale: $('distinct-sale').checked,
    });
    manualId = undefined;
    $('desc').value = '';
    $('amount').value = '';
    updateState(updated);
    $('cash-status').textContent = 'Movimentação registrada como autodeclarada.';
  });
};

$('import').onclick = () => runAction('cash-status', async () => {
  await api('/api/open-finance/connect', '');
});

function closePixReview() {
  pendingPix = undefined;
  $('pix-review').hidden = true;
}

$('pix-form').oninput = () => {
  if (pendingPix && !operationInProgress) {
    closePixReview();
    $('pix-status').textContent = 'Os dados mudaram. Revise o Pix novamente.';
  }
};

$('pix-form').onsubmit = event => {
  event.preventDefault();
  if (!state || operationInProgress) return;
  const cents = amountFrom($('pix-value'));
  if (!cents || cents > state.balanceCents) {
    closePixReview();
    $('pix-status').textContent = 'Confira o valor e o saldo disponível.';
    return;
  }
  const person = $('pix-person').selectedOptions[0].textContent;
  pendingPix = { id: crypto.randomUUID(), cents, operation: $('pix-person').value };
  $('pix-summary').textContent = `Enviar ${money(cents)} para ${person}?`;
  $('pix-review').hidden = false;
  $('pix-status').textContent = 'Confira os dados antes de confirmar.';
  $('pix-confirm').focus();
};

$('pix-cancel').onclick = () => {
  if (operationInProgress) return;
  closePixReview();
  $('pix-status').textContent = 'Envio cancelado.';
  $('pix-value').focus();
};

$('pix-confirm').onclick = async () => {
  if (!pendingPix || operationInProgress) return;
  const fields = pendingPix;
  const controls = ['pix-confirm', 'pix-cancel', 'pix-value', 'pix-person'].map($);
  controls.forEach(control => { control.disabled = true; });
  const success = await runAction('pix-status', async () => {
    updateState(await api('/api/demo/pix', fields));
    closePixReview();
    $('pix-value').value = '';
    $('pix-status').textContent = `Pix simulado de ${money(fields.cents)} concluído. Comprovante: ${fields.id}.`;
  });
  controls.forEach(control => { control.disabled = false; });
  if (success) $('pix-value').focus();
  else if (pendingPix) $('pix-confirm').focus();
};

$('receive-form').oninput = () => { receiptId = undefined; };
$('receive-form').onsubmit = async event => {
  event.preventDefault();
  if (!state || operationInProgress) return;
  const input = $('receive-value');
  const cents = amountFrom(input);
  if (!cents) return;
  receiptId ??= crypto.randomUUID();
  const button = $('receive-form').querySelector('button');
  input.disabled = button.disabled = true;
  await runAction('receive-status', async () => {
    const id = receiptId;
    updateState(await api('/api/demo/pix', { id, cents, operation: 'receive' }));
    receiptId = undefined;
    input.value = '';
    $('receive-status').textContent = `${money(cents)} recebidos na simulação. Comprovante: ${id}.`;
  });
  input.disabled = button.disabled = false;
};

function showPassport(document) {
  const payload = document.payload;
  $('p-person').textContent = payload.person;
  $('p-activity').textContent = payload.activity;
  const closed = payload.monthly.filter(month => !month.partial);
  const average = averages(closed.map(month => ({
    sale: month.bank.salesCents + month.imported.salesCents + month.declared.salesCents,
    cost: month.bank.costsCents + month.imported.costsCents + month.declared.costsCents,
    draw: month.bank.drawsCents + month.imported.drawsCents + month.declared.drawsCents,
  })));
  const seen = source => payload.monthly.reduce((sum, month) => sum + month[source].count, 0);
  $('period').textContent = `Período: ${payload.from} a ${payload.to}`;
  $('p-income').textContent = average ? money(average.sale) : 'Sem mês fechado';
  $('p-cost').textContent = average ? money(average.cost + average.draw) : 'Sem mês fechado';
  $('p-net').textContent = average ? money(average.sale - average.cost - average.draw) : 'Sem mês fechado';
  $('p-source').textContent = `${seen('bank')} da conta simulada · ${seen('imported')} do histórico externo · ${seen('declared')} autodeclarados.`;
  $('p-count').textContent = `${closed.length} meses fechados com dados · ${payload.entryCount} lançamentos.`;
  const body = $('p-monthly');
  body.replaceChildren();
  for (const month of payload.monthly) {
    for (const [key, label] of [['bank', 'Conta simulada'], ['imported', 'Histórico externo'], ['declared', 'Autodeclarado']]) {
      const totals = month[key];
      if (!totals.count) continue;
      const row = node('tr');
      for (const value of [month.month + (month.partial ? ' (parcial)' : ''), label,
        money(totals.salesCents), money(totals.costsCents), money(totals.drawsCents)]) {
        row.append(node('td', value));
      }
      body.append(row);
    }
  }
  $('p-id').textContent = `Documento ${payload.id} · esquema ${payload.schemaVersion}`;
  $('p-hash').textContent = `Ed25519 · chave ${document.issuerId}`;
  $('p-issued').textContent = 'Emitido em ' + new Date(payload.issuedAt).toLocaleString('pt-BR');
}

$('passport-form').onsubmit = async event => {
  event.preventDefault();
  if (operationInProgress) return;
  $('issue').disabled = true;
  $('passnotice').textContent = 'Emitindo passaporte…';
  await runAction('passnotice', async () => {
    signedDocument = await api('/api/passports/issue', { from: $('passport-from').value, to: $('passport-to').value });
    showPassport(signedDocument);
    $('doc').hidden = false;
    $('passnotice').textContent = 'Retrato do período emitido. Exporte o JSON para compartilhar e conferir a assinatura.';
    $('print').disabled = $('share').disabled = false;
  });
  $('issue').disabled = false;
};

$('print').onclick = () => { if (signedDocument) window.print(); };
$('share').onclick = () => {
  if (!signedDocument) return;
  const url = URL.createObjectURL(new Blob([JSON.stringify(signedDocument, null, 2)], { type: 'application/json' }));
  const link = node('a');
  link.href = url;
  link.download = `metis-passaporte-${signedDocument.payload.id}.json`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
};

$('verify-file').onchange = async event => {
  const request = ++verificationRequest;
  const result = $('verify-result');
  result.className = '';
  result.textContent = 'Verificando assinatura…';
  try {
    const file = event.target.files[0];
    if (!file) { result.textContent = ''; return; }
    if (file.size > 180000) throw new Error('O arquivo ultrapassa o limite da demonstração.');
    const envelope = JSON.parse(await file.text());
    if (!['METIS-DEMO', 'LASTRO-DEMO'].includes(envelope.payload?.type)
      || envelope.algorithm !== 'Ed25519' || !/^[a-f0-9]{64}$/.test(envelope.issuerId)
      || !/^[A-Za-z0-9+/=]+$/.test(envelope.signature)) {
      throw new Error('Selecione um JSON exportado pelo passaporte.');
    }
    const bytes = new TextEncoder().encode(JSON.stringify(envelope.payload));
    const encoded = btoa(Array.from(bytes, byte => String.fromCharCode(byte)).join(''));
    const verification = await api('/api/passports/verify', [envelope.issuerId, envelope.signature, encoded].join('\n'));
    if (request !== verificationRequest) return;
    result.className = verification.valid ? 'good' : 'bad';
    if (!verification.valid) result.textContent = 'Assinatura inválida, versão não reconhecida ou emissor desconhecido.';
    else if (verification.legacy) result.textContent = 'Assinatura válida do emissor local. Documento legado, emitido a partir de dados fornecidos pelo navegador.';
    else result.textContent = `Assinatura válida do emissor demonstrativo Métis. Documento ${envelope.payload.id}. A renda não foi certificada.`;
  } catch (failure) {
    if (request !== verificationRequest) return;
    result.className = 'bad';
    result.textContent = failure instanceof SyntaxError ? 'O arquivo precisa conter um JSON válido.' : failure.message;
  }
};

function drawMei() {
  const count = local.checks.filter(Boolean).length;
  $('home-mei').textContent = `${count}/${meiSteps.length} etapas`;
  $('mei-progress').textContent = `${count} de ${meiSteps.length} etapas marcadas`;
  $('mei-bar').style.width = `${100 * count / meiSteps.length}%`;
}

for (const [index, title] of meiSteps.entries()) {
  const label = node('label', title);
  label.className = 'check';
  const input = node('input');
  input.type = 'checkbox';
  input.checked = local.checks[index];
  input.onchange = () => {
    local.checks[index] = input.checked;
    drawMei();
    savePreferences();
  };
  label.prepend(input);
  $('mei-checks').append(label);
}
drawMei();

function drawCredit(average) {
  creditEstimate = undefined;
  $('apply').disabled = true;
  const output = $('credit-result');
  const fields = ['loan', 'term', 'rate', 'shock', 'reserve'].map($);
  if (!average || !fields.every(input => input.value && input.checkValidity())) {
    output.textContent = average ? 'Confira os valores da simulação.' : 'A simulação precisa de um mês fechado com movimentações.';
    return;
  }
  const [principal, term, rate, shock, reserve] = fields.map(input => Number(input.value));
  const estimate = estimateCredit({
    principal: Math.round(principal * 100), term, monthlyRate: rate, income: average.sale,
    costs: average.cost + average.draw, reserve: Math.round(reserve * 100), revenueDrop: shock,
  });
  const { installment, total, interest, yearlyRate, base, stressed, fits } = estimate;
  output.replaceChildren(
    node('small', 'Parcela mensal estimada'),
    Object.assign(node('div', money(installment)), { className: 'value' }),
    node('p', `Total estimado: ${money(total)} · juros estimados: ${money(interest)}`),
    node('p', `Juros: ${rate.toLocaleString('pt-BR')}% ao mês · ${yearlyRate.toLocaleString('pt-BR', { maximumFractionDigits: 2 })}% ao ano equivalente`),
    Object.assign(node('p', `Sobra após parcela e reserva: ${money(base)}`), { className: 'pill' }),
    Object.assign(node('p', `Sobra com queda de receita de ${shock}%: ${money(stressed)}`), { className: 'pill' }),
    Object.assign(node('p', fits ? 'O caixa permanece positivo ou zerado nos cenários simulados.'
      : 'O caixa ficaria negativo. Simule um valor menor ou considere economizar antes de investir.'), { className: 'notice' }),
  );
  creditEstimate = estimate;
  $('apply').disabled = !fits;
}

for (const key of ['loan', 'term', 'rate', 'shock', 'reserve', 'purpose']) {
  $(key).oninput = () => {
    $('application').textContent = '';
    $('credit-review').hidden = true;
    if (state) drawCredit(closedAverages());
  };
}
$('apply').onclick = () => {
  if (!creditEstimate?.fits) return;
  $('credit-confirm-summary').textContent = `${$('purpose').value}: parcela estimada de ${money(creditEstimate.installment)} e custo total de ${money(creditEstimate.total)}.`;
  $('credit-review').hidden = false;
  $('credit-confirm').focus();
};
$('credit-cancel').onclick = () => {
  $('credit-review').hidden = true;
  $('apply').focus();
};
$('credit-confirm').onclick = () => {
  if (!creditEstimate?.fits || $('credit-review').hidden) return;
  $('credit-review').hidden = true;
  $('application').textContent = 'Interesse registrado nesta sessão demonstrativa. Nenhuma proposta foi enviada.';
  $('apply').focus();
};

function drawCard() {
  $('card-toggle').textContent = local.cardBlocked ? 'Desbloquear cartão' : 'Bloquear cartão';
  $('card-toggle').setAttribute('aria-pressed', local.cardBlocked);
  $('card-state').textContent = `Cartão virtual ${local.cardBlocked ? 'bloqueado' : 'ativo'} (simulação)`;
}
drawCard();
$('card-toggle').onclick = () => {
  local.cardBlocked = !local.cardBlocked;
  drawCard();
  $('card-message').textContent = local.cardBlocked ? 'Cartão bloqueado na demonstração.' : 'Cartão desbloqueado na demonstração.';
  savePreferences();
};

for (const id of preferences) {
  $(id).checked = Boolean(local.preferences[id]);
  document.body.classList.toggle(id, $(id).checked);
  $(id).onchange = () => {
    local.preferences[id] = $(id).checked;
    document.body.classList.toggle(id, $(id).checked);
    savePreferences();
  };
}

function speak() {
  if (!window.speechSynthesis) {
    $('speech-status').textContent = 'Leitura indisponível neste navegador. Use seu leitor de tela.';
    return;
  }
  window.speechSynthesis.cancel();
  const phrase = new SpeechSynthesisUtterance(document.querySelector('.screen.active').innerText);
  phrase.lang = 'pt-BR';
  phrase.rate = 0.9;
  window.speechSynthesis.speak(phrase);
}
$('read-page').onclick = speak;
$('read-current').onclick = speak;
$('stop-read').onclick = () => window.speechSynthesis?.cancel();

$('reset-demo').onclick = () => {
  if (operationInProgress || !window.confirm('Zerar as movimentações e redefinir as preferências? O cadastro será preservado.')) return;
  runAction('global-status', async () => {
    await api('/api/demo/reset', '');
    localStorage.setItem(storageKey, JSON.stringify({ checks: meiSteps.map(() => false), cardBlocked: false, preferences: {} }));
    location.reload();
  });
};

async function loadState() {
  $('reload-demo').hidden = true;
  try {
    updateState(await api('/api/demo/state'));
    $('global-status').textContent = '';
  } catch (failure) {
    $('global-status').textContent = failure.message;
    $('reload-demo').hidden = false;
  }
}
$('reload-demo').onclick = loadState;
showScreen(accountScreen(location.hash), Boolean(location.hash));
setupProfile(api, go);
loadState();
