const menu = document.querySelector('.mobile-menu');
const toggle = menu.querySelector('summary');

menu.querySelectorAll('a[href^="#"]').forEach(anchor => {
  anchor.addEventListener('click', () => {
    menu.open = false;
  });
});

menu.addEventListener('keydown', event => {
  if (event.key === 'Escape' && menu.open) {
    menu.open = false;
    toggle.focus();
  }
});
