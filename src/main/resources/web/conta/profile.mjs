/** Cadastro e projeção do perfil demonstrativo retornado pela API. */
export function setupProfile(api, go) {
  const form = document.getElementById('profile-form');
  const name = document.getElementById('profile-name');
  const activity = document.getElementById('profile-activity');
  const cpf = document.getElementById('profile-cpf');
  let pendingCpf = false;
  const summary = document.getElementById('profile-summary');
  const status = document.getElementById('profile-status');
  const retry = document.getElementById('profile-retry');
  const submit = document.getElementById('profile-submit');
  const action = document.getElementById('profile-action');
  let saving = false;

  function render(result) {
    const { name, activity } = result.profile;
    document.getElementById('account-greeting').textContent = `Olá, ${name.split(/\s+/u)[0]}`;
    document.getElementById('business-activity').textContent = activity;
    document.getElementById('card-holder').textContent = name.toLocaleUpperCase('pt-BR');
    document.getElementById('profile-summary-name').textContent = name;
    document.getElementById('profile-summary-activity').textContent = activity;
    pendingCpf = Boolean(result.pendingCpf);
    if (pendingCpf) {
      document.getElementById('profile-name').value = name;
      document.getElementById('profile-activity').value = activity;
      document.getElementById('profile-name').readOnly = true;
      document.getElementById('profile-activity').readOnly = true;
    }
    action.textContent = result.registered ? 'Meu perfil' : 'Cadastrar perfil';
    form.hidden = result.registered;
    summary.hidden = !result.registered;
    retry.hidden = true;
  }

  async function load() {
    retry.hidden = true;
    status.textContent = 'Carregando cadastro…';
    try {
      render(await api('/api/demo/profile'));
      status.textContent = pendingCpf ? 'Informe o CPF de teste para concluir seu cadastro.' : '';
    } catch (failure) {
      status.textContent = failure.message;
      retry.hidden = false;
    }
  }

  retry.onclick = load;
  form.onsubmit = async event => {
    event.preventDefault();
    if (saving) return;
    if (!name.value.trim() || !activity.value.trim()) {
      status.textContent = 'Informe um nome fictício e a atividade do negócio.';
      (!name.value.trim() ? name : activity).focus();
      return;
    }

    let focusAfterSave;
    saving = true;
    name.readOnly = activity.readOnly = cpf.readOnly = submit.disabled = true;
    status.textContent = 'Salvando cadastro…';
    try {
      const result = await api('/api/demo/profile', { name: name.value, activity: activity.value, cpf: cpf.value });
      render(result);
      form.reset();
      retry.hidden = true;
      status.textContent = 'Cadastro salvo. Seu perfil estará disponível na próxima vez que abrir a conta.';
      focusAfterSave = document.getElementById('profile-continue');
    } catch (failure) {
      status.textContent = failure.message;
      retry.hidden = failure.status !== 409;
      focusAfterSave = retry.hidden ? submit : retry;
    } finally {
      saving = false;
      name.readOnly = activity.readOnly = pendingCpf;
      cpf.readOnly = submit.disabled = false;
      if (document.getElementById('profile').classList.contains('active')) focusAfterSave?.focus();
    }
  };
  document.getElementById('profile-continue').onclick = () => go('home');
  load();
}
