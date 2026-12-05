function topic(id, title, text, link) {
  return { id, title, text, link, href: '/orientacoes?tema=' + id };
}

export const menus = [
  { id: 'para-voce', title: 'Para você', groups: [
    { title: 'Conheça nossos serviços', items: [
      topic('credito', 'Empréstimo e financiamento', 'Simule crédito para começar ou ampliar seu negócio. A ferramenta mostra a parcela, o custo estimado e o impacto no caixa. As condições são fictícias. Uma linha para retomada do negócio após a maternidade está em estudo.', ['/conta#credito', 'Simular crédito']),
      topic('conta-corrente', 'Conta corrente', 'Abra a conta de teste e conheça o saldo, o extrato e as movimentações.', ['/abrir-conta', 'Abra sua conta']),
      topic('cartao', 'Cartão de crédito', 'Conheça o cartão fictício da Métis e experimente os controles de bloqueio.', ['/conta#cartoes', 'Ver cartões']),
      topic('investimentos', 'Investimentos', 'Área prevista para organizar reservas e apresentar opções de investimento. A demonstração ainda não realiza aplicações.'),
      topic('consorcios', 'Consórcios', 'Serviço em estudo. A demonstração ainda não tem grupos ou cotas disponíveis.'),
      topic('seguros', 'Seguros', 'Serviço em estudo para proteção do negócio. A demonstração ainda não oferece contratação ou cobertura.'),
      topic('cambio', 'Câmbio de viagem', 'Serviço previsto para viagens internacionais. Cotações e operações de câmbio ainda estão indisponíveis.'),
      topic('correspondentes', 'Correspondentes em outros países', 'A rede de correspondentes internacionais é uma proposta. A Métis ainda não tem parceiros cadastrados.'),
      topic('passaporte', 'Passaporte financeiro', 'Reúna as evidências do seu trabalho e veja de onde vêm os dados do seu histórico.', ['/conta#passaporte', 'Ver passaporte financeiro']),
    ] },
    { title: 'Resolva', items: [
      topic('boletos', 'Boletos', 'A emissão e o pagamento de boletos são serviços previstos. Explore o Pix para demonstrar movimentações.', ['/conta#pix', 'Abrir Pix']),
      topic('comprovantes', 'Comprovantes', 'Ao confirmar um Pix simulado, você recebe o identificador da operação. Confira também o lançamento no extrato.', ['/conta#extrato', 'Abrir extrato']),
      topic('cadastro-positivo', 'Cadastro Positivo', 'A consulta e o envio de informações para gestores de Cadastro Positivo ainda não estão integrados.'),
      topic('portabilidade', 'Portabilidade de crédito', 'A transferência de um contrato de crédito para outra instituição é uma funcionalidade futura.'),
      topic('scr', 'Sistema de Informações de Crédito', 'A Métis ainda não consulta nem envia informações ao SCR.'),
      topic('renegociacao', 'Renegociação de dívidas', 'A renegociação depende da existência de um contrato ativo. A demonstração ainda não emite contratos.'),
    ] },
    { title: 'Outros perfis', items: [
      topic('private', 'Métis Private Bank', 'Proposta para empreendedoras com maior volume financeiro e necessidades de gestão de patrimônio. Em estudo.'),
      topic('total-black', 'Métis Total Black', 'Proposta de segmento para mulheres com maior capital de giro. Condições e elegibilidade em estudo.'),
    ] },
  ] },
  { id: 'passaporte-menu', title: 'Passaporte financeiro', groups: [
    { title: 'Conheça o passaporte', items: [
      topic('como-funciona', 'Como funciona', 'O passaporte resume os registros do negócio por período e distingue movimentações simuladas, extratos fictícios e dados declarados. A assinatura permite verificar a integridade do arquivo.', ['/conta#passaporte', 'Ver passaporte financeiro']),
      topic('quem-pode', 'Quem pode emitir', 'Na demonstração, qualquer pessoa pode testar a emissão com dados fictícios. O fluxo considera também quem trabalha por conta própria sem CNPJ.', ['/abrir-conta', 'Abra sua conta']),
      topic('usar-passaporte', 'Como usar o passaporte', 'Exporte o JSON para compartilhar os dados e imprima uma versão para leitura. O aceite como evidência de renda depende da instituição que recebe o documento.', ['/conta#passaporte', 'Abrir meu passaporte']),
    ] },
    { title: 'Crie seu passaporte', items: [
      topic('inscricao', 'Inscrição', 'Comece com um cadastro fictício. Depois, organize as movimentações do seu negócio e escolha um período para emissão.', ['/abrir-conta', 'Começar cadastro']),
      topic('emitir', 'Como criar meu passaporte financeiro', 'Abra Passaporte financeiro, selecione o período e escolha Emitir passaporte. Você pode baixar o JSON e imprimir o relatório.', ['/conta#passaporte', 'Emitir passaporte']),
      topic('verificar', 'Verificar um passaporte', 'Abra a área de verificação e selecione o JSON emitido pela mesma instalação da Métis para conferir a assinatura.', ['/conta#verificar', 'Verificar passaporte']),
    ] },
  ] },
  { id: 'ajuda', title: 'Ajuda', groups: [
    { title: 'Ajuda para você', items: [
      topic('central', 'Central de ajuda', 'Encontre orientações de uso e explicações sobre os termos da conta.', ['/conta#ajuda', 'Abrir central de ajuda']),
      topic('acessibilidade', 'Ajuda e acessibilidade', 'Ajuste o tamanho do texto, ative contraste maior ou use a leitura em voz alta quando o navegador oferecer esse recurso.', ['/conta#ajuda', 'Abrir acessibilidade']),
      topic('letramento', 'Entenda os termos do banco', 'Veja explicações em linguagem simples sobre saldo, juros, formalização e passaporte financeiro.', ['/conta#ajuda', 'Ver orientações']),
    ] },
    { title: 'Dúvidas frequentes', items: [
      topic('duvida-passaporte', 'Como criar o passaporte financeiro', 'Selecione um período no Passaporte financeiro e escolha Emitir passaporte. A tela permite baixar e imprimir os dados.', ['/conta#passaporte', 'Ir ao passaporte']),
      topic('fatura', 'Fatura', 'O cartão é fictício. A consulta de faturas será oferecida quando houver um produto de cartão contratado.', ['/conta#cartoes', 'Ver cartão']),
      topic('limite', 'Limite', 'A demonstração usa saldo simulado e não disponibiliza limite contratado. Você pode explorar os cenários no simulador.', ['/conta#credito', 'Simular crédito']),
      topic('duvida-cartao', 'Cartão', 'Veja como bloquear e desbloquear o cartão fictício diretamente na área de cartões.', ['/conta#cartoes', 'Ver cartão']),
    ] },
    { title: 'Fale com a gente', items: [
      topic('app', 'App Métis', 'A versão disponível abre pelo navegador do celular. O aplicativo para instalação ainda não está publicado.', ['/conta', 'Abrir conta pelo navegador']),
      topic('telefones', 'Telefones de atendimento', 'Os telefones de atendimento da Métis ainda não foram publicados. Consulte as orientações disponíveis na Central de ajuda.', ['/conta#ajuda', 'Abrir central de ajuda']),
      topic('agencias', 'Encontrar agências', 'A Métis ainda não tem agências físicas cadastradas. A agência solicitada no acesso da demonstração é um código de teste.'),
      topic('saque', 'Saque digital', 'O saque digital é uma proposta. A demonstração ainda não permite gerar códigos de saque ou retirar dinheiro.'),
    ] },
  ] },
];

export const topics = [
  ...menus.flatMap(menu => menu.groups.flatMap(group => group.items)),
  topic('pix', 'Pix', 'Experimente simular um envio ou recebimento e confira o lançamento no seu extrato.', ['/conta#pix', 'Abrir Pix']),
  topic('meu-negocio', 'Meu negócio', 'Acompanhe o caixa e organize vendas, custos e movimentações do negócio.', ['/conta#negocio', 'Abrir Meu negócio']),
];

function normalize(text) {
  return text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}

export function searchTopics(query) {
  const words = normalize(query).trim().split(/\s+/).filter(Boolean);
  if (!words.length) return [];
  return topics.filter(topic => {
    const content = normalize(topic.title + ' ' + topic.text);
    return words.every(word => content.includes(word));
  });
}
