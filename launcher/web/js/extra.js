/* Arquivos por Wi-Fi e mensagens do celular (companion). Só funcionam dentro do app Android. */
(function () {
  'use strict';
  const $ = s => document.querySelector(s), app = window.app, nativo = window.MeeAparelho;
  const esc = t => String(t == null ? '' : t).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);
  const tela = nome => {
    const s = document.createElement('section');
    s.id = 's-' + nome; s.className = 'secao';
    $('main').appendChild(s);
    return s;
  };
  const arq = tela('arq'), msg = tela('msg');
  const icone = document.createElement('button');
  icone.id = 'msg-icone';
  icone.hidden = true;
  icone.setAttribute('aria-label', 'Mensagens');
  icone.innerHTML = '<svg viewBox="0 0 24 24"><path d="M4 5h16v11H9l-5 4z"/></svg><i></i>';
  $('#barra').appendChild(icone);
  icone.addEventListener('click', () => app.ir('msg'));

  // atalhos nos ajustes
  const atalhos = document.createElement('label');
  atalhos.innerHTML = 'Celular<span class="seg"><button data-abre="arq">Arquivos por Wi-Fi</button><button data-abre="msg">Mensagens</button></span>';
  const cfg = $('.carro-cfg');
  if (cfg) cfg.appendChild(atalhos);
  atalhos.addEventListener('click', e => { e.preventDefault(); const b = e.target.closest('[data-abre]'); if (b) app.ir(b.dataset.abre); });

  if (!nativo || !nativo.arquivos) {
    arq.innerHTML = msg.innerHTML = '<p class="vazio">Só funciona no app</p>';
    return;
  }
  const ler = f => { try { return JSON.parse(nativo[f]()); } catch (e) { return {}; } };
  const tam = n => n > 1048576 ? (n / 1048576).toFixed(1) + ' MB' : Math.ceil(n / 1024) + ' KB';
  const ativa = s => s.classList.contains('ativa');
  let ultimoArq = '', ultimoMsg = '', rapidas = ['Estou dirigindo, respondo depois', 'Chego já', 'OK'];

  function pintarArquivos() {
    const a = ler('estadoArquivos');
    const itens = (a.arquivos || []).map(f => `<li><b>${esc(f.nome)}</b><small>${tam(f.tamanho)}</small>` +
      (/\.apk$/i.test(f.nome) ? `<button data-instalar="${esc(f.nome)}">Instalar</button>` : '') + '</li>').join('');
    const como = a.endereco
      ? `<p>No celular ou no PC, na mesma rede, abra</p><h2>${esc(a.endereco)}</h2><p>Senha</p><h2 class="senha">${esc(a.senha)}</h2>`
      : `<h2>${a.ligado ? 'Sem rede Wi-Fi' : 'Desligado'}</h2><button data-ligar>Ligar</button>`;
    const html = `<div class="como">${como}</div><div class="pasta"><h3>Download</h3><ul>${itens || '<li><small>Vazio</small></li>'}</ul></div>`;
    if (html !== ultimoArq) arq.innerHTML = ultimoArq = html;
  }
  arq.addEventListener('click', e => {
    const b = e.target.closest('button');
    if (!b) return;
    if (b.dataset.instalar) nativo.instalar(b.dataset.instalar);
    else { nativo.arquivos(true); pintarArquivos(); }
  });

  function pintarMensagens() {
    const m = ler('estadoCelular');
    const novas = (m.mensagens || []).filter(x => !x.estado).length;
    const conectado = /^conectado/.test(m.situacao || '');
    icone.hidden = !conectado;
    icone.querySelector('i').textContent = novas || '';
    if (!ativa(msg)) return;
    const lista = (m.mensagens || []).slice().reverse().map(x => {
      const botoes = x.responde === false ? '' : rapidas.map((r, i) => `<button data-id="${esc(x.id)}" data-rapida="${i}">${r}</button>`).join('');
      return `<li><b>${esc(x.remetente || x.conversa)}</b><small>${esc(x.app)} · ${new Date(x.recebida).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' })}</small>` +
        `<p>${esc(x.texto)}</p>${x.estado ? `<small>${esc(x.estado)}</small>` : `<div>${botoes}</div>`}</li>`;
    }).join('');
    const dica = conectado ? '' : '<p>Abra o app mee 3008 no celular. Pareie o celular por Bluetooth ou ligue a central no hotspot dele.</p>';
    const html = `<div class="par"><img class="mee" src="fotos/mee.png" alt="mee"><img class="emblema" src="fotos/emblema-3008.png" alt="3008">` +
      `<h3>${esc(m.situacao)}</h3>${dica}<button data-ligar="${m.ligado ? 0 : 1}">${m.ligado ? 'Desligar' : 'Ligar'}</button>` +
      `<small>${esc(m.bluetooth)}</small></div><ul>${conectado ? lista || '<li><small>Sem mensagens</small></li>' : ''}</ul>`;
    if (html !== ultimoMsg) msg.innerHTML = ultimoMsg = html;
  }
  msg.addEventListener('click', e => {
    const b = e.target.closest('button');
    if (!b) return;
    if (b.dataset.rapida) nativo.responder(b.dataset.id, rapidas[+b.dataset.rapida]);
    else if (b.dataset.ligar) nativo.parear(b.dataset.ligar === '1');
    else return;
    pintarMensagens();
  });

  document.addEventListener('tela', e => {
    nativo.arquivos(e.detail === 'arq');        // a troca só fica ligada com a tela aberta
    if (e.detail === 'arq') { ultimoArq = ''; pintarArquivos(); }
    if (e.detail === 'msg') { ultimoMsg = ''; pintarMensagens(); }
  });
  setInterval(() => { if (ativa(arq)) pintarArquivos(); pintarMensagens(); }, 1500);
})();
