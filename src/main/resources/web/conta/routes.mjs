const routes = Object.freeze({
  home: 'inicio',
  profile: 'cadastro',
  account: 'extrato',
  pix: 'pix',
  cards: 'cartoes',
  cash: 'negocio',
  credit: 'credito',
  passport: 'passaporte',
  mei: 'mei',
  help: 'ajuda',
  verify: 'verificar',
});

export function accountHash(screen) {
  return Object.hasOwn(routes, screen) ? '#' + routes[screen] : '';
}

export function accountScreen(hash) {
  return Object.keys(routes).find(screen => accountHash(screen) === hash) || 'home';
}
