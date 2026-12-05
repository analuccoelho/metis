# Métis

Protótipo funcional de fintech para o **Hackathon Conectadas 2026 — Crédito sem Barreiras**. Mariana, manicure fictícia, registra vendas, separa o caixa do negócio, reúne evidências em um passaporte verificável e compara o impacto de uma parcela em seu orçamento.

## Executar

### Demonstração com o JAR

Extraia o ZIP. No Windows, abra `Iniciar-Metis.cmd` na pasta extraída com Java 21 e Python 3.10 ou superior instalados. O iniciador escolhe uma porta livre e imprime o endereço. Em qualquer sistema, também é possível abrir o terminal nessa pasta e executar:

```powershell
java -jar .\metis-demo.jar
```

O Java usa `py -3` no Windows e `python3` no Linux/macOS para abrir o SQLite. Se o executável estiver em outro local, defina `METIS_PYTHON` com o caminho de `python.exe` na configuração de execução ou no terminal.

Abra o endereço impresso no terminal. O comando direto tenta [localhost:8080](http://localhost:8080) por padrão e escolhe uma porta livre se a 8080 estiver ocupada. Uma porta explícita definida por `METIS_PORT` continua sendo respeitada. A página pública fica em `/`, a conta em `/conta` e a abertura em `/abrir-conta`. Use somente dados fictícios. O servidor é local e atende uma única conta de teste. Para trocar a porta, defina `$env:METIS_PORT = '8081'` antes de iniciar. `METIS_DATA` define onde o banco SQLite e as chaves são guardados. O padrão é `data/` na pasta em que o processo roda. As antigas variáveis `LASTRO_PORT` e `LASTRO_DATA` continuam aceitas.

### Desenvolvimento no IntelliJ IDEA

1. Abra a pasta extraída que contém o `pom.xml`, como projeto Maven. Selecione **JDK 21** no SDK do projeto e na configuração de execução.
2. Execute o método `main` em `src/main/java/br/com/metis/MetisApplication.java`, com a raiz do projeto como diretório de trabalho.
3. Abra [localhost:8080](http://localhost:8080). A interface é servida pela mesma aplicação que oferece a API.

Alternativas com o **JDK 21 completo** incluem `powershell -NoProfile -ExecutionPolicy Bypass -File .\run.ps1` no Windows e `sh run.sh` no Linux/macOS. Para empacotar com Maven use `mvn package` e execute `java -jar target/metis-0.7.0-SNAPSHOT.jar`. A primeira resolução dos plugins Maven pode exigir acesso à internet.

## Estrutura do projeto

- `br.com.metis.MetisApplication` inicializa o servidor local.
- `br.com.metis.web` recebe as requisições HTTP, valida a entrada e publica os arquivos do navegador.
- `br.com.metis.profile` valida e persiste o cadastro demonstrativo.
- `br.com.metis.ledger` registra as movimentações, calcula o saldo e fornece o retrato financeiro.
- `br.com.metis.passport` monta, assina e verifica o passaporte.
- `br.com.metis.shared` contém a serialização JSON comum.
- `br.com.metis.storage` liga o Java ao banco SQLite por meio do adaptador local em `src/main/resources/storage`. O adaptador usa o módulo `sqlite3` do Python e consultas parametrizadas.
- `src/main/resources/web/site` contém a porta de entrada pública e o menu responsivo.
- `src/main/resources/web/conta` contém a área demonstrativa, seus módulos e as rotas de tela. Os links usam fragmentos para suportar atualização, cópia da URL e navegação Voltar/Avançar dentro da conta.

## Arquitetura e semântica da demo

| Fluxo | Implementação | Escopo |
|---|---|---|
| Cadastro | Formulário do navegador, validação na API Java e gravação na tabela `demo_profile` de `data/metis.sqlite3` | Um perfil fictício por instalação. O nome e a atividade aparecem na conta e nas próximas emissões do passaporte. |
| Conta, Pix, extrato e negócio | Livro único, centavos inteiros, tabela `ledger_entries` no SQLite, confirmação de Pix e identificador idempotente | Saldo e operações fictícios. Extrato histórico importado e registros manuais não alteram o saldo bancário. |
| Caixa | Vendas, custos, retiradas e transferências próprias. Conexão externa prevista via Open Finance. Anulação preserva registro e retira seu valor dos totais. | Uma venda manual que coincide em data e valor com um Pix já recebido exige confirmação de que é outra venda. Conciliação completa e importação de arquivos externos seguem pendentes. |
| Passaporte | Período selecionável, ID único, versão de esquema, totais por mês e fonte, assinatura Ed25519, exportação JSON e impressão | Assinado a partir do livro no servidor. Só há confiança em documentos emitidos pela chave local. O PDF é uma impressão do conteúdo do JSON. |
| Crédito | Parcela Price, custo estimado, taxa equivalente anual, cenários base e adverso, revisão antes de registrar interesse | Juros fictícios. IOF, tarifas e seguros estão fora do cálculo. O interesse fica na sessão. |
| Formalização e cartões | Checklist MEI, link oficial e controle de cartão fictício. Estado e preferências gravados no navegador. | O checklist é autodeclarado e o cartão é simulado. |
| Acessibilidade | Texto ampliado, alto contraste, modo essencial, leitura opcional, rótulos, avisos anunciáveis e foco em ações de revisão | Auditoria com leitor de tela e regressão visual ainda pendentes. |

O navegador chama a API Java. A API valida as regras e usa o SQLite para consultar e gravar o cadastro e as movimentações. Cada alteração do livro é transacional, e uma revisão impede que duas gravações sobrescrevam o mesmo histórico. Use uma instância da aplicação por diretório de dados. O backend deriva o snapshot a partir dos registros ativos e omite descrições individuais do JSON. Dezembro de 2026 é parcial. Os totais do período incluem o mês corrente, mas médias e simulação de crédito usam meses fechados com dados. A guarda de coincidência Pix/manual não resolve pagamentos distribuídos em datas ou valores diferentes.

O reset limpa o histórico demonstrativo e redefine as preferências deste navegador. O cadastro é preservado. Para testar outro cadastro, inicie a demonstração com `METIS_DATA` apontando para uma pasta nova. Sem cadastro, a API mantém Mariana Alves como perfil de exemplo. A chave do emissor é preservada, então os passaportes já exportados continuam verificáveis. Preserve `data/` no computador emissor e mantenha a chave privada fora do Git. Uma nova instalação gera sua própria chave. Revogação, expiração, distribuição confiável da chave pública, verificação remota, autenticação, múltiplas contas e integrações financeiras ficam para etapas futuras.

A v0.4 abre um livro de demonstração novo. Preferências, checklist e estado de cartão da v0.3 podem ser reaproveitados no mesmo navegador e origem. O histórico financeiro que a v0.3 guardava no navegador não migra para o novo livro. Arquivos antigos assinados continuam verificáveis com o mesmo par de chaves e ficam explicitamente identificados como legados, pois a v0.3 assinava dados fornecidos pelo navegador.

### Atualizar a versão 0.6 com dados existentes

Pare a aplicação anterior. Na configuração do IntelliJ, aponte `METIS_DATA` para a pasta `data` anterior ou copie a pasta inteira para a raiz extraída da versão 0.7 antes da primeira execução. Se houver `demo-profile.txt` ou `demo-ledger.tsv`, o servidor importa os registros em uma transação inicial, preserva os arquivos antigos e reutiliza as chaves do passaporte. Se `metis.sqlite3` já estiver inicializado, ele é a fonte dos dados e a importação não se repete. Novas movimentações feitas no SQLite não são copiadas para os arquivos antigos.

O SQLite é um banco local para a demonstração. O Java continua responsável pelas regras, e o pequeno adaptador Python executa as operações SQL. Uma implantação com múltiplas usuárias exigirá autenticação, isolamento de contas e uma estratégia de persistência adequada a essa carga.

### Conta zerada e histórico externo

Contas novas começam com saldo zero e extrato vazio. A atualização remove os lançamentos automáticos identificados como amostra. Se a conta anterior já tinha Pix registrado, preserva seu saldo de abertura anterior para manter a conciliação. Cadastros anteriores completam o CPF de teste sem perder o perfil. Para manter uma cópia reversível, pare a instância e copie a pasta `data` antes de iniciar a nova versão.

Conectar outro banco exige consentimento por instituição e um conector autorizado pelo ecossistema Open Finance. Até habilitá-lo, o botão informa a indisponibilidade. Um futuro extrato externo compõe evidências do negócio e não movimenta o saldo da conta Métis.

### Site público

O cabeçalho reúne Para você, Passaporte financeiro, Ajuda, busca, acesso por agência e conta e o formulário Abra sua conta. A busca usa o mesmo catálogo de orientações que alimenta os menus. Produtos futuros e canais sem endereço oficial têm páginas informativas.

O acesso exige um cadastro demonstrativo com CPF de teste concluído. Use `000.000.001-91` no formulário. O número é descartado após a validação e somente o estado de conclusão é gravado. Use a agência `0001` e a conta `000001-9`. Esses números identificam a conta de teste e não são credenciais de autenticação. A área de demonstração continua disponível nos atalhos de navegação.

### API local

| Método e caminho | Entrada / resposta |
|---|---|
| `GET /api/health` | Estado e modo da aplicação |
| `GET /api/demo/profile` | Informa se há cadastro e retorna o perfil ativo, de exemplo ou cadastrado |
| `POST /api/demo/profile` | Formulário com `name`, `activity` e `cpf`. Retorna 201 na primeira gravação, 200 ao repetir os mesmos dados e 409 se já houver outro perfil. |
| `POST /api/demo/access` | Valida agência e conta da demonstração e a existência do cadastro |
| `GET /api/demo/state` | Saldo, data de referência e livro |
| `POST /api/demo/pix` | Formulário com `id` UUID, `cents` e `operation` igual a `receive`, `supplier` ou `personal` |
| `POST /api/demo/manual` | Formulário com `id` UUID, `date`, `description`, `cents`, `kind` e, quando aplicável, `distinctSale=true` |
| `POST /api/demo/void` | Formulário com `id` do lançamento autodeclarado |
| `POST /api/open-finance/connect` | Indisponível até habilitar um conector autorizado. Retorna 503 e não carrega dados de exemplo. |
| `POST /api/demo/reset` | Limpa os lançamentos e zera o saldo de abertura. |
| `POST /api/passports/issue` | Formulário com `from` e `to` em formato AAAA-MM. Retorna envelope assinado. |
| `POST /api/passports/verify` | Chave identificada por fingerprint, assinatura Base64 e JSON compacto em UTF-8 codificado em Base64, em três linhas |

Os campos de formulário são codificados como URL. O envelope carrega o objeto `payload` com ordem de campos fixa. Para verificar a assinatura Ed25519 da Métis, a API usa os bytes de `METIS-PASSPORT-v1\n` seguidos pela versão compacta do JSON com a ordem original. No verificador da interface, a edição de uma cópia do arquivo permite demonstrar a detecção de adulteração.

## Testes e evidências

- `python tests/api_test.py <caminho-para-o-jar>` inicia e reinicia o servidor em portas efêmeras e cobre saldo inicial zero, centavos, insuficiência, idempotência concorrente, deduplicação, anulação, período, proveniência, reset, assinatura e adulteração.
- `node --test tests/credit.test.mjs` cobre uma referência de parcelas Price, taxa zero e déficit no cenário adverso.
- Execute `br.com.metis.passport.PassportSelfTest` pela classe de teste no IntelliJ para rodar o teste criptográfico herdado. É um programa independente e não é descoberto pelo Maven como caso JUnit.
- O cadastro é exercitado nos testes HTTP, incluindo persistência após reinício, conflito concorrente, rejeição de entrada inválida e uso do perfil no JSON assinado. A execução interativa no navegador, o Maven, o PowerShell e o IntelliJ não foram verificados neste ambiente. A auditoria WCAG permanece pendente.

## Roteiro de apresentação

0. Comece no site público. Clique em **Abra sua conta**, informe nome, atividade e CPF de teste e clique em **Cadastrar perfil**. Use **Ir para minha conta** para conferir a saudação. Recarregue a página para confirmar a persistência.
1. Comece com o saldo inicial de **R$ 0,00**. Na Área Pix, simule receber **R$ 100,00**. Mostre **R$ 100,00** no extrato e o mesmo lançamento em Meu negócio.
2. Registre outra venda em dinheiro, de **R$ 60,00**, e um custo de material, de **R$ 25,00**. Abra o passaporte, selecione junho a dezembro e emita. Na tabela de dezembro, compare conta simulada e lançamentos autodeclarados.
3. Exporte o JSON e verifique na área Verificar passaporte. Salve uma cópia, altere o nome fictício ou um total no objeto `payload` e mostre que a cópia é rejeitada. A banca vê a integridade do histórico e de onde vieram os dados.
4. Mostre o checklist MEI e a opção de levar o passaporte em arquivo. Use o botão de impressão para salvar uma versão legível em PDF.
5. Simule **R$ 2.000,00 em 12 meses**, com **2% ao mês** e queda de **15%** da receita. Aumente a queda para **55%** para mostrar o bloqueio do interesse simulado.

Antes de apresentar, confira impressão, exportação e reimportação do JSON no navegador usado pela equipe. Teste navegação por teclado, foco de Pix, modo essencial, contraste, largura de 320 pixels, zoom de 200% e leitura com NVDA ou TalkBack. Confirme com a organização se o desafio foi registrado no painel da competição.

## Git e colaboração

O pacote inclui um arquivo `metis-historico.bundle` com a branch `feat/metis-demo` e as tags `v0.3-baseline`, `v0.4-demo-rc1`, `v0.5-demo-rc1` `v0.6-web-rc1` e `v0.7-db-rc1`. Para abrir uma cópia versionada com o Git, execute no PowerShell:

```powershell
git clone -b feat/metis-demo .\metis-historico.bundle metis-git
```

Se o repositório da equipe já tiver histórico, preserve o histórico remoto e integre por branch e pull request. Confirme o repositório e as permissões da equipe antes do envio. Exclua dados de demonstração locais, arquivos de chave e credenciais ao preparar a publicação.
