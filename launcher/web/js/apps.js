/* Tela de Apps em páginas e escolha do app de cada botão. A lista vem do Android (window.MeeAparelho.apps). Nunca usa o ícone colorido do app. */
(function () {
  'use strict';
  const $ = s => document.querySelector(s), app = window.app, CHAVE = 'mee3008-botoes';
  const nativo = window.MeeAparelho && window.MeeAparelho.apps ? window.MeeAparelho : null;
  const esc = t => String(t).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);

  let instalados = [];
  if (nativo) try { instalados = JSON.parse(nativo.apps()); } catch (e) { instalados = []; }
  instalados.sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR'));

  // ícones de linha próprios; o que não tem desenho leva a inicial
  const L = d => `<svg viewBox="0 0 24 24">${d}</svg>`;
  const DESENHOS = [
    [/bluetooth/i, L('<path d="M7 7l10 10-5 4V3l5 4L7 17"/>')],
    [/equal/i, L('<path d="M6 4v16M12 4v16M18 4v16M4 9h4M10 15h4M16 8h4"/>')],
    [/v[ií]deo|youtube$|newpipe/i, L('<rect x="3" y="5" width="18" height="14" rx="2"/><path d="M10 9l5 3-5 3z"/>')],
    [/arquivo|file/i, L('<path d="M3 6h6l2 2h10v11H3z"/>')],
    [/galeria|foto/i, L('<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M3 17l5-5 4 4 3-3 6 5"/><circle cx="16" cy="9" r="1.5"/>')],
    [/chrome|navegador|browser/i, L('<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c-6 6-6 12 0 18 6-6 6-12 0-18"/>')],
    [/loja|store/i, L('<path d="M5 8h14l-1 12H6zM9 8a3 3 0 016 0"/>')],
    [/calc/i, L('<rect x="5" y="3" width="14" height="18" rx="2"/><path d="M8 7h8M8 12h1M12 12h0M16 12h0M8 16h1M12 16h0M16 16h0"/>')],
    [/aux|link|cabo/i, L('<path d="M9 3v5M15 3v5M7 8h10v4a5 5 0 01-10 0zM12 17v4"/>')]
  ];
  const DA_CASA = { 'com.waze': 'seta', 'com.google.android.apps.maps': 'pino', 'com.spotify.music': 'nota',
    'com.google.android.apps.youtube.music': 'play', 'com.nwd.radio': 'radio', 'com.nwd.android.phone': 'fone',
    'com.nwd.bt.music': 'bt', 'com.nwd.android.music.ui': 'nota' };
  function icone(a) {
    if (DA_CASA[a.pacote]) return app.svg(DA_CASA[a.pacote]);
    const d = DESENHOS.find(([re]) => re.test(a.nome));
    return d ? d[1] : L(`<circle cx="12" cy="12" r="9"/><text x="12" y="16">${esc(a.nome.charAt(0).toUpperCase())}</text>`);
  }

  // botões que o usuário pode trocar. "da": tela da própria launcher usada como padrão
  const BOTOES = [
    { id: 'nav', nome: 'Navegação', dock: 'nav', da: 'nav', ico: 'seta' },
    { id: 'fone', nome: 'Telefone', dock: 'fone', da: 'fone', ico: 'fone', grade: 5 },
    { id: 'waze', nome: 'Waze', padrao: 'com.waze', ico: 'seta', grade: 1 },
    { id: 'maps', nome: 'Maps', padrao: 'com.google.android.apps.maps', ico: 'pino', grade: 2 },
    { id: 'spotify', nome: 'Spotify', padrao: 'com.spotify.music', ico: 'nota', grade: 3 },
    { id: 'ytm', nome: 'YT Music', padrao: 'com.google.android.apps.youtube.music', ico: 'play', grade: 4 },
    { id: 'radio', nome: 'Rádio', padrao: 'com.nwd.radio', ico: 'radio', grade: 6 },
    { id: 'zlink', nome: 'ZLink', padrao: 'com.zjinnova.zlink', ico: 'apps', grade: 7 },
    { id: 'arq', nome: 'Arquivos', da: 'arq', ico: 'pasta', grade: 8,
      svg: '<svg viewBox="0 0 24 24"><path d="M3 6h6l2 2h10v11H3z"/></svg>' },
    { id: 'msg', nome: 'Mensagens', da: 'msg', ico: 'msg', grade: 9,
      svg: '<svg viewBox="0 0 24 24"><path d="M4 5h16v11H9l-5 4z"/></svg>' },
    { id: 'cfg', nome: 'Ajustes', da: 'config', ico: 'cfg', grade: 10 }
  ];
  let escolhas = {};
  try { escolhas = JSON.parse(localStorage.getItem(CHAVE)) || {}; } catch (e) { /* sem armazenamento */ }
  const pacoteDe = b => escolhas[b.id] || b.padrao || null;      // null = tela da launcher
  const achar = p => instalados.find(a => a.pacote === p);

  function abrirApp(pacote, nome) {
    if (!nativo || !nativo.abrir(pacote)) app.toast(nome + ' não está instalado');
  }
  function usar(b) {
    const p = pacoteDe(b);
    if (!p) return app.ir(b.da);
    abrirApp(p, (achar(p) || b).nome);
  }

  // ---------- as páginas ----------
  const secao = $('#s-apps');
  secao.innerHTML = '<div class="paginas"></div><div class="pontos"></div>';
  const paginas = secao.querySelector('.paginas'), pontos = secao.querySelector('.pontos');
  function montar() {
    const principais = BOTOES.filter(b => b.grade && (b.da || achar(pacoteDe(b)))).sort((a, b) => a.grade - b.grade);
    const usados = principais.map(pacoteDe);
    const tile = (atr, desenho, nome) => `<button ${atr}>${desenho}<b>${esc(nome)}</b></button>`;
    const primeira = principais.map(b => {
      const trocado = escolhas[b.id] && achar(escolhas[b.id]);
      return tile(`data-botao="${b.id}"`, trocado ? icone(trocado) : b.svg || app.svg(b.ico), trocado ? trocado.nome : b.nome);
    });
    const demais = instalados.filter(a => !usados.includes(a.pacote)).map(a => tile(`data-pacote="${esc(a.pacote)}"`, icone(a), a.nome));
    const juntos = primeira.concat(demais), todas = [];
    for (let i = 0; i < juntos.length; i += 8) todas.push(juntos.slice(i, i + 8));
    paginas.innerHTML = todas.map(p => `<div class="pagina">${p.join('')}</div>`).join('');
    pontos.innerHTML = todas.map((p, i) => `<button data-pg="${i}" aria-label="Página ${i + 1}"></button>`).join('');
    paginas.scrollLeft = 0; marcarPagina();
  }
  const pagina = () => Math.round(paginas.scrollLeft / (paginas.clientWidth || 1));
  const marcarPagina = () => [...pontos.children].forEach((b, i) => b.classList.toggle('on', i === pagina()));
  paginas.addEventListener('scroll', marcarPagina);
  const irPagina = i => paginas.scrollTo({ left: Math.max(0, Math.min(pontos.children.length - 1, i)) * paginas.clientWidth, behavior: 'smooth' });
  pontos.addEventListener('click', e => { if (e.target.dataset.pg) irPagina(+e.target.dataset.pg); });
  // um arraste anda UMA página, por mais rápido que seja (a rolagem livre do Android fica desligada)
  let de = null, arrastou = false;
  paginas.addEventListener('pointerdown', e => { de = { x: e.clientX, p: pagina() }; arrastou = false; });
  window.addEventListener('pointermove', e => { if (de && Math.abs(e.clientX - de.x) > 14) arrastou = true; });
  window.addEventListener('pointerup', e => {
    if (!de) return;
    const d = e.clientX - de.x;
    if (Math.abs(d) > 40) irPagina(de.p + (d < 0 ? 1 : -1));
    de = null;
  });
  window.addEventListener('pointercancel', () => de = null);
  paginas.addEventListener('click', e => {
    const b = e.target.closest('button');
    if (!b || arrastou) { arrastou = false; return; }
    if (b.dataset.botao) return usar(BOTOES.find(x => x.id === b.dataset.botao));
    abrirApp(b.dataset.pacote, achar(b.dataset.pacote).nome);
  });

  // barra de baixo: navegação e telefone abrem o app escolhido
  document.addEventListener('click', e => {
    const b = e.target.closest('#dock [data-ir]');
    const botao = b && BOTOES.find(x => x.dock === b.dataset.ir);
    if (botao && pacoteDe(botao)) usar(botao);      // sem app escolhido: a tela da própria launcher
  }, true);

  // ---------- ajustes ----------
  const ajuste = document.createElement('div');
  ajuste.className = 'botoes-cfg';
  $('.config').appendChild(ajuste);
  const atual = b => { const p = pacoteDe(b); return !p ? 'Da launcher' : (achar(p) || { nome: 'Não instalado' }).nome; };
  const listar = () => { ajuste.innerHTML = BOTOES.map(b => `<button data-trocar="${b.id}"><span>${b.nome}</span><b>${esc(atual(b))}</b><i>Trocar</i></button>`).join(''); };

  const folha = document.createElement('div');
  folha.id = 'escolher-app';
  folha.hidden = true;
  document.getElementById('tela').appendChild(folha);
  let alvo = null;
  ajuste.addEventListener('click', e => {
    const b = e.target.closest('[data-trocar]');
    if (!b) return;
    alvo = BOTOES.find(x => x.id === b.dataset.trocar);
    folha.innerHTML = `<header><h2>${alvo.nome}</h2><button data-x>Fechar</button></header><div class="lista">` +
      `<button data-usar="">${alvo.da ? 'Da launcher' : 'Padrão'}</button>` +
      instalados.map(a => `<button data-usar="${esc(a.pacote)}" class="${a.pacote === pacoteDe(alvo) ? 'on' : ''}">${icone(a)}${esc(a.nome)}</button>`).join('') + '</div>';
    folha.hidden = false;
  });
  folha.addEventListener('click', e => {
    const b = e.target.closest('button');
    if (!b) return;
    if (b.dataset.usar !== undefined) {
      if (b.dataset.usar) escolhas[alvo.id] = b.dataset.usar; else delete escolhas[alvo.id];
      try { localStorage.setItem(CHAVE, JSON.stringify(escolhas)); } catch (erro) { /* sem armazenamento */ }
      listar(); montar();
    }
    folha.hidden = true;
  });
  document.addEventListener('tela', () => { folha.hidden = true; });
  listar(); montar();
})();
