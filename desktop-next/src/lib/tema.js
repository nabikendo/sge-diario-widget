// Aparência (claro/escuro/OLED) e paleta de cor (tema) do app, aplicadas no <html>.
export const PALETAS = [
  { id: 'lavanda', rotulo: 'Lavanda', destaque: '#6b54ee', fundo: ['#d8cffd', '#fcd9ec', '#cde5fb'] },
  { id: 'oceano', rotulo: 'Oceano', destaque: '#0b6fa8', fundo: ['#bfe3f3', '#bdf0e6', '#cbd9fb'] },
  { id: 'floresta', rotulo: 'Floresta', destaque: '#1c7c54', fundo: ['#c3e8cf', '#eaf3bd', '#bfe8e0'] },
  { id: 'porsol', rotulo: 'Pôr do sol', destaque: '#b4500f', fundo: ['#ffd7bd', '#ffe3a8', '#ffc9d3'] },
  { id: 'grafite', rotulo: 'Grafite', destaque: '#3d4660', fundo: ['#dfe2eb', '#e9e4ee', '#d9e4ea'] },
];

const TEMAS = ['sistema', 'claro', 'escuro', 'oled'];
const consultaEscuro = typeof window !== 'undefined' && typeof window.matchMedia === 'function'
  ? window.matchMedia('(prefers-color-scheme: dark)')
  : null;
let temaAtual = 'sistema';

/**
 * Aplica o tema escolhido no <html>: classe "dark" (usada pelo CSS e pelos componentes Tailwind/Liquid Glass),
 * classe "oled" (preto puro) e color-scheme (controles nativos e vidro líquido).
 * "Claro" e "escuro" valem mesmo quando o tema do sistema é o oposto — inclusive fora do Electron (prévia).
 */
function pintarTema() {
  const el = document.documentElement;
  const forcado = temaAtual === 'claro' ? false : (temaAtual === 'escuro' || temaAtual === 'oled' ? true : null);
  const escuro = forcado ?? Boolean(consultaEscuro?.matches);
  el.classList.toggle('dark', escuro);
  el.classList.toggle('oled', temaAtual === 'oled');
  el.dataset.tema = temaAtual;
  el.style.colorScheme = escuro ? 'dark' : 'light';
}

consultaEscuro?.addEventListener?.('change', () => { if (temaAtual === 'sistema') pintarTema(); });

/** Aplica o tema escolhido: 'sistema' | 'claro' | 'escuro' | 'oled'. */
export function aplicarTema(tema) {
  temaAtual = TEMAS.includes(tema) ? tema : 'sistema';
  pintarTema();
}

/** Paleta de cor: o atributo data-paleta troca o destaque e o fundo colorido (Lavanda é a base, sem atributo). */
export function aplicarPaleta(paleta) {
  const el = document.documentElement;
  if (paleta && paleta !== 'lavanda' && PALETAS.some((p) => p.id === paleta)) el.setAttribute('data-paleta', paleta);
  else el.removeAttribute('data-paleta');
}
