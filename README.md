# mee 3008

Launcher Android para a multimídia do **Peugeot 3008 (1ª geração)** com central Android e **rede CAN**, feita para quem não tem ADB.

Projeto independente, sem ligação com a Peugeot nem com o fabricante da central. **Em teste:** use por sua conta e risco.

## Em que foi desenvolvido

- Central com Spreadtrum uis8581a2h10, sistema da NWD, Android 10, tela 1024×600, WebView 80
- App de rede CAN de fábrica: `com.nwd.can.setting`
- Sem ADB, e o pendrive não serviu. A instalação foi feita baixando o APK pela rede.

Em outra central, mesmo parecida, algumas coisas podem não funcionar.

## O que tem

| Função | Situação |
|---|---|
| Tela inicial com o carro, faróis e portas | portas e faróis vistos no carro; o resto do visual testado em emulador |
| Trip e consumo lidos da tela do computador de bordo | precisa da permissão de acessibilidade |
| Música, navegação com mapa próprio, atalhos de apps | testado em emulador e navegador |
| Navegação: favoritos, rotas alternativas, velocidade e limite da via | testado em emulador |
| Aprender caminhos até lugares salvos, paradas pelo desvio, recálculo, ditado por voz | **ainda não testados** |
| Troca de arquivos por Wi-Fi (abre no navegador do celular) | testado em emulador |
| Mensagens do celular (com o app companion) | central testada com um celular simulado; companion não testado em celular |
| Atualização automática por este repositório | ainda não testada em uso |
| Temperatura externa e velocidade pela rede CAN | **não funcionam** até agora; a velocidade pode vir do GPS |
| Interceptar os botões Home e da alavanca, avisar chamada | não confirmados no carro |

## Instalar

Baixe o `mee3008.apk` em **Releases**, abra na central e aceite a instalação. O Android pede confirmação, inclusive nas atualizações.

## Segurança

O app **só escuta** a rede CAN. Ele não manda comando para o carro, não apaga código de falha e não zera a trip. Não contribua com envio de quadros desconhecidos para a rede do veículo.

## Peça ajuda ao Claude para a sua central

Sua central é diferente ou algo não funcionou? Copie o texto abaixo no [Claude Code](https://claude.com/claude-code), dentro de uma cópia deste repositório:

```text
Tenho um Peugeot 3008 (ou parecido) com uma multimídia Android e quero fazer o mee 3008 funcionar nela.
Antes de mudar qualquer coisa:
1. Leia o README e o código deste repositório e me explique, em português simples, o que o app espera da central.
2. Pergunte o modelo da central, a versão do Android, se tenho ADB, pendrive ou só a rede, e o que já funciona.
3. Proponha os testes um de cada vez, do mais seguro para o mais arriscado, dizendo o que eu faço no carro,
   o que devo observar e o que me mandar (foto da tela, por exemplo). Não presuma que tenho ADB.
4. Com os resultados, ajuste o código para a minha central.
Regras: com o carro parado; apenas escutar a rede CAN; não enviar comando nenhum ao veículo;
não apagar código de falha; não pedir minhas senhas; avisar antes de qualquer passo que possa travar a central.
```

Se funcionar (ou não) na sua central, abra uma *issue* contando o modelo e o que aconteceu.
