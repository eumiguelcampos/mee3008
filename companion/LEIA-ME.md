# Companion (celular)

Repassa mensagens do WhatsApp, Telegram e SMS para a central e devolve a resposta pela própria notificação.
Sem WhatsApp Web, sem cliente não oficial, sem servidor e sem guardar conversa. Código próprio.

**Estado:** escrito e compilado para conferir erros. **Nenhum APK foi gerado e nada foi testado em celular.**
Falta também o lado da central (ponte nativa na launcher); o protótipo usa mensagens simuladas.

## Partes (`src/br/com/mee/companion3008`)

| Arquivo | Faz |
|---|---|
| `Mensagens.java` | lê as notificações e responde por elas; não sabe de transporte |
| `Ligacao.java` | Bluetooth e rede local, código, sinal de vida; não sabe de mensagens |
| `NotificacoesService.java` | junta os dois, carro escolhido e aviso fixo |
| `MainActivity.java` | a tela do app |

## Protocolo (versão 1)

Uma linha JSON por evento. A central manda no máximo 4096 bytes por linha.

| Sentido | Evento |
|---|---|
| central → celular | `{"tipo":"ola","versao":1,"codigo":"123456"}` |
| central → celular | `{"tipo":"resposta","id","texto"}` |
| central → celular | `{"tipo":"pong"}` a cada `ping` |
| celular → central | `{"tipo":"ola","versao":1}` |
| celular → central | `{"tipo":"msg","id","app","conversa","remetente","texto","hora","responde","foto"}` |
| celular → central | `{"tipo":"removida","id"}` |
| celular → central | `{"tipo":"enviada","id","ok"}` |
| celular → central | `{"tipo":"ping"}` a cada 10 s |

- `foto` é opcional: JPEG 96×96 em base64.
- 30 s sem nada da central derruba a ligação.
- A central mostra "Não enviada" se `enviada` não chegar ou vier com `ok:false`.

## Ligação

- Bluetooth clássico (RFCOMM) com aparelho pareado, ou TCP na porta 8377 dentro do ponto de acesso do celular.
- A central precisa mandar o código de 6 dígitos mostrado no app.
- Pelo Wi-Fi o texto vai sem criptografia própria; quem protege é a senha do ponto de acesso.
- Escolhendo o carro no app, ele só escuta enquanto o Bluetooth desse carro estiver conectado.

## A conferir no aparelho

- Se o Bluetooth da central for um módulo separado, que apps comuns não acessam, a ligação vai pelo Wi-Fi.
- O Android 12 ou mais novo pode recusar o aviso fixo com o app em segundo plano; o envio continua sem ele.
- Alguns fabricantes encerram serviços mesmo assim; liberar o app na economia de bateria.
- Formato das notificações de grupo e mensagens seguidas em cada app.
- APK instalado por fora no Android 13+ precisa de "configurações restritas" liberadas.
- Consumo de bateria: não medido.
