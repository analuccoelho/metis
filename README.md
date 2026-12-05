# LASTRO Bank

> Seu trabalho. Seu crédito. Seu futuro.

Protótipo de fintech inclusiva para o Hackathon Conectadas 2026, desafio **Crédito sem barreiras**. A conta demonstrativa conecta movimentações, organização financeira, passaporte portátil, formalização assistida e simulação de crédito. O passaporte não é holerite, DECORE ou comprovação de renda oficial.

## Começar pelo IntelliJ IDEA

1. Instale o JDK 21 e o Git. Confira `java -version`, `javac -version` e `git --version`.
2. Extraia o ZIP em uma pasta de trabalho. No IntelliJ, use **File > Open** e selecione a pasta `lastro-bank` (contém `pom.xml`). Importe como projeto Maven e selecione JDK 21 em Project Structure. O Maven pode precisar de internet na primeira importação.
3. Abra `src/main/java/br/com/lastro/LastroApplication.java` e execute o método `main` pelo botão verde.
4. Abra http://localhost:8080 no navegador. Não abra diretamente o HTML pelo sistema de arquivos: a emissão depende da API.

### Alternativa sem Maven (PowerShell)

Na raiz do projeto:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\run.ps1
```

Linux/macOS: `./run.sh`. Para outra porta, defina `LASTRO_PORT` (por exemplo `$env:LASTRO_PORT = '8081'`). O servidor escuta apenas em loopback; não é um servidor de produção.

### Estrutura

```text
lastro-bank/
  pom.xml
  run.ps1 / run.sh
  src/main/java/br/com/lastro/
    LastroApplication.java       # HTTP e rotas
    PassportService.java         # assinatura Ed25519
  src/main/resources/web/
    index.html                   # dez telas originais
    styles.css                   # design, responsividade, acessibilidade
    app.js                       # operações e navegação demonstrativas
  src/test/java/br/com/lastro/
    PassportSelfTest.java        # teste criptográfico independente
```

### O que funciona no escopo da demo

- Saldo, extrato, Pix de envio/recebimento, cartão, gestão do negócio e MEI são simulações locais.
- Dados fictícios e preferências de acessibilidade ficam no `localStorage`; o botão Reiniciar demonstração limpa esse estado. Não existe login ou banco de dados compartilhado.
- A média financeira considera meses fechados anteriores a dezembro de 2026; recebimentos do mês em andamento ficam no histórico e no passaporte. Transferências próprias não entram nas vendas.
- A emissão chama uma API Java que assina o JSON com Ed25519. A verificação usa a chave pública do emissor local, rejeitando adulterações. O arquivo JSON deve acompanhar a impressão/PDF; a impressão não é um PDF assinado.
- O servidor cria o par de chaves localmente em `data/` (ignorado pelo Git). Preserve esse diretório para verificar documentos emitidos nesse ambiente. Não envie chaves privadas ao repositório. Não há certificado ICP-Brasil, fonte bancária autenticada ou reconhecimento de outros bancos. O emissor assina um snapshot vindo do navegador, não certifica sua veracidade.
- O simulador de crédito é client-side, usa juros hipotéticos e teste de queda no faturamento. Não é análise real, não contém CET completo e não concede crédito.
- O protótipo mantém contraste, fontes maiores, modo simplificado, leitura em voz alta dependente do navegador, navegação por teclado e controles rotulados. A conformidade WCAG 2.2 AA ainda não foi auditada.

### Rotas HTTP

| Método | Rota | Objetivo |
|---|---|---|
| GET | `/api/health` | Verificar a API |
| POST | `/api/passports/issue` | Assinar snapshot JSON de demonstração (corpo UTF-8) |
| POST | `/api/passports/verify` | Verificar emissor, assinatura e payload (três linhas: ID, assinatura Base64, payload Base64) |

### Git e colaboração

Crie um repositório vazio chamado `lastro-bank` no GitHub (privado até definirem a visibilidade, se o edital permitir). Não marque a opção de criar README se usar o README deste ZIP. Substitua `SEU-USUARIO` abaixo:

```powershell
git init -b main
git add .
git diff --cached --stat
git commit -m "feat: initial Lastro Bank hackathon MVP"
git remote add origin https://github.com/SEU-USUARIO/lastro-bank.git
git push -u origin main
```

Convide as colegas nas configurações do repositório. Cada uma trabalha em branch própria, abre pull request e revisa a integração:

```powershell
git switch main
git pull --ff-only
git switch -c feat/passaporte
# editar arquivos
git add .
git commit -m "feat: improve financial passport"
git push -u origin feat/passaporte
```

Não publique credenciais, dados pessoais, chaves privadas ou extratos reais. Use dados sintéticos, conforme o hackathon.

### Testes

No PowerShell:

```powershell
New-Item -ItemType Directory -Force out | Out-Null
$files = @(Get-ChildItem src -Recurse -Filter '*.java' | ForEach-Object FullName)
javac -encoding UTF-8 --release 21 -d out @files
java -cp out br.com.lastro.PassportSelfTest
```

O teste é um programa Java independente, não um teste JUnit executado automaticamente pelo Maven. Na preparação do ZIP, a compilação Java, a sintaxe JS, os endpoints HTTP, a emissão/validação e a rejeição de adulteração passaram. O navegador automatizado bloqueou acesso ao servidor local no ambiente de preparação; os testes funcionais manuais abaixo ainda são necessários.

## Roteiro da apresentação

1. Abra o app e mostre a conta e o saldo da manicure fictícia Mariana.
2. Área Pix: simule receber R$ 100; confirme no extrato e no histórico. Recarregue a tela e confirme a persistência.
3. Emita o passaporte, exporte JSON e salve PDF. Em Verificar passaporte, importe o JSON e confira a assinatura; altere um valor em uma cópia e verifique que ela é rejeitada.
4. Mostre a jornada MEI e explique que a formalização não é requisito para ter conta.
5. Simule crédito de R$ 2.000 em 12 meses e depois force um cenário de déficit; verifique o bloqueio de interesse simulado.
6. Mostre contraste, fonte maior, modo simplificado, navegação por teclado e mobile. Teste também com leitor de tela; não declare conformidade sem auditoria.

## Próximas entregas

- P0: validar jornada de ponta a ponta, melhorar navegação mobile e mensagens, testar teclado e leitor de tela.
- P0: separar evidência autodeclarada de origem bancária, validar snapshot no backend e evoluir o passaporte com ID, metodologia e confirmação do destinatário.
- P1: transformar a API em Spring Boot, introduzir testes JUnit, persistência, autenticação e autorização; usar uma única fonte de verdade para transações e cálculos monetários com BigDecimal.
- P1: Open Finance e crédito via instituição parceira autorizada; validação jurídica, segurança, LGPD, reconhecimento institucional do passaporte e verificação pública controlada. Não são funcionalidades atuais.

A escolha inicial de Java 21 sem dependências externas e frontend HTML/CSS/JS preserva o mockup e minimiza instalações no hackathon. A evolução para React/TypeScript e Spring Boot será incremental após a demonstração estável.
