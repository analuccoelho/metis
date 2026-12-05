import { menus, searchTopics } from './catalog.mjs';

function element(tag, text, className) {
  const node = document.createElement(tag);
  if (text) node.textContent = text;
  if (className) node.className = className;
  return node;
}

const navigation = document.getElementById('site-nav');
for (const { id, title, groups } of menus) {
  const dropdown = element('details', '', 'site-dropdown');
  dropdown.id = id;
  dropdown.name = 'metis-nav';
  const toggle = element('summary', title);
  const panel = element('div', '', 'dropdown-panel');
  for (const group of groups) {
    const column = element('div', '', 'menu-column');
    const list = element('ul');
    for (const item of group.items) {
      const row = element('li');
      const link = element('a', item.title);
      link.href = item.href;
      row.append(link);
      list.append(row);
    }
    column.append(element('h2', group.title), list);
    panel.append(column);
  }
  dropdown.append(toggle, panel);
  navigation.append(dropdown);
}

function closeMenus() {
  navigation.querySelectorAll('details[open]').forEach(menu => { menu.open = false; });
}

navigation.addEventListener('keydown', event => {
  const menu = event.target.closest('details[open]');
  if (event.key === 'Escape' && menu) {
    menu.open = false;
    menu.querySelector('summary').focus();
  }
});
document.addEventListener('click', event => {
  if (!navigation.contains(event.target)) closeMenus();
});

const dialog = document.getElementById('site-search');
document.getElementById('open-search').onclick = () => {
  closeMenus();
  dialog.showModal();
};
document.getElementById('search-form').onsubmit = event => {
  event.preventDefault();
  const results = document.getElementById('search-results');
  const items = searchTopics(document.getElementById('search-query').value);
  results.replaceChildren();
  for (const item of items) {
    const row = element('li');
    const link = element('a', item.title);
    link.href = item.href;
    row.append(link, element('p', item.text));
    results.append(row);
  }
  document.getElementById('search-status').textContent = items.length
    ? `${items.length} ${items.length === 1 ? 'resultado encontrado' : 'resultados encontrados'}.`
    : 'Nenhum resultado. Tente palavras como Pix, crédito, conta ou passaporte.';
};

const access = document.getElementById('account-access');
const accessButton = access.querySelector('button');
const accessStatus = document.getElementById('access-status');
access.onsubmit = async event => {
  event.preventDefault();
  if (accessButton.disabled) return;
  accessButton.disabled = true;
  accessStatus.textContent = 'Consultando a conta…';
  try {
    const response = await fetch('/api/demo/access', { method: 'POST', body: new URLSearchParams(new FormData(access)) });
    const result = await response.json();
    if (response.ok) location.assign('/conta');
    else accessStatus.textContent = result.error;
  } catch {
    accessStatus.textContent = 'Não foi possível acessar a conta. Tente novamente.';
  } finally {
    accessButton.disabled = false;
  }
};
