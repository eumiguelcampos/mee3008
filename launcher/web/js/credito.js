/* Crédito nas telas internas, na abertura e em Sobre. A tela inicial fica limpa. */
(function () {
  'use strict';
  const CREDITO = 'Desenvolvido por mee Automation', VERSAO = '0.6.0';
  const tela = document.getElementById('tela');

  const rodape = document.createElement('div');
  rodape.id = 'credito';
  rodape.textContent = CREDITO;
  tela.appendChild(rodape);
  const marcar = nome => tela.classList.toggle('com-credito', nome !== 'inicio');
  document.addEventListener('tela', e => marcar(e.detail));
  marcar((document.querySelector('.secao.ativa') || {}).id === 's-inicio' ? 'inicio' : '');

  const sobre = document.createElement('div');
  sobre.className = 'sobre';
  sobre.innerHTML = `<h2>mee 3008</h2><p>Versão ${VERSAO}</p><p>${CREDITO}</p>`;
  document.querySelector('.config').appendChild(sobre);

  const abertura = document.getElementById('abertura');      // já vem na página, para aparecer primeiro
  const sair = () => { abertura.classList.add('indo'); setTimeout(() => abertura.remove(), 500); };
  abertura.addEventListener('click', sair);
  setTimeout(sair, 2200);
})();
