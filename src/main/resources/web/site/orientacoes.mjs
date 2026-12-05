import { topics } from './catalog.mjs';

const id = new URLSearchParams(location.search).get('tema');
const item = topics.find(topic => topic.id === id);
if (item) {
  document.title = item.title + ' | Métis';
  document.getElementById('guidance-title').textContent = item.title;
  document.getElementById('guidance-text').textContent = item.text;
  if (item.link) {
    const action = document.getElementById('guidance-action');
    [action.href, action.textContent] = item.link;
    action.hidden = false;
  }
} else {
  document.getElementById('guidance-text').textContent = 'Esta orientação não está disponível. Volte ao início para consultar os serviços.';
}
