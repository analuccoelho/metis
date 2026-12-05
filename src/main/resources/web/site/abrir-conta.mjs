const form = document.getElementById('opening-form');
const submit = form.querySelector('button');
const summary = document.getElementById('opening-summary');
const status = document.getElementById('opening-status');
const retry = document.getElementById('opening-retry');

function show(result, focus = false) {
  form.hidden = result.registered;
  summary.hidden = !result.registered;
  if (result.registered) document.getElementById('opening-profile').textContent = result.profile.name;
  if (result.pendingCpf) {
    form.elements.name.value = result.profile.name;
    form.elements.activity.value = result.profile.activity;
    form.elements.name.readOnly = form.elements.activity.readOnly = true;
  }
  status.textContent = result.pendingCpf ? 'Informe o CPF de teste para concluir seu cadastro.' : '';
  if (focus && result.registered) document.getElementById('opening-summary-title').focus();
}

async function load() {
  retry.hidden = true;
  status.textContent = 'Consultando o cadastro…';
  try {
    const response = await fetch('/api/demo/profile');
    if (!response.ok) throw new Error();
    show(await response.json());
  } catch {
    status.textContent = 'Não foi possível consultar o cadastro.';
    retry.hidden = false;
  }
}

form.onsubmit = async event => {
  event.preventDefault();
  if (submit.disabled) return;
  submit.disabled = true;
  status.textContent = 'Criando a conta…';
  retry.hidden = true;
  try {
    const response = await fetch('/api/demo/profile', { method: 'POST', body: new URLSearchParams(new FormData(form)) });
    const result = await response.json();
    if (response.ok) {
      form.elements.cpf.value = '';
      show(result, true);
    }
    else {
      status.textContent = result.error;
      retry.hidden = response.status !== 409;
    }
  } catch {
    status.textContent = 'Não foi possível criar a conta. Tente novamente.';
  } finally {
    submit.disabled = false;
  }
};

retry.onclick = load;
load();
