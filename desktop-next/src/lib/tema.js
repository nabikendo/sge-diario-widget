// Aparência (claro/escuro/OLED) e paleta de cor (tema) do app, aplicadas no <html>.
export const PALETAS = [
  { id: 'lavanda', rotulo: 'Lavanda', destaque: '#6b54ee', fundo: ['#d8cffd', '#fcd9ec', '#cde5fb'] },
  { id: 'oceano', rotulo: 'Oceano', destaque: '#0b6fa8', fundo: ['#bfe3f3', '#bdf0e6', '#cbd9fb'] },
  { id: 'floresta', rotulo: 'Floresta', destaque: '#1c7c54', fundo: ['#c3e8cf', '#eaf3bd', '#bfe8e0'] },
  { id: 'porsol', rotulo: 'Pôr do sol', destaque: '#b4500f', fundo: ['#ffd7bd', '#ffe3a8', '#ffc9d3'] },
  { id: 'grafite', rotulo: 'Grafite', destaque: '#3d4660', fundo: ['#dfe2eb', '#e9e4ee', '#d9e4ea'] },
];

/** Marca o <html> com a classe "oled" quando o tema escolhido é o escuro OLED (preto puro). */
export function aplicarTema(tema) {
  document.documentElement.classList.toggle('oled', tema === 'oled');
}

/** Paleta de cor: o atributo data-paleta troca o destaque e o fundo colorido (Lavanda é a base, sem atributo). */
export function aplicarPaleta(paleta) {
  const el = document.documentElement;
  if (paleta && paleta !== 'lavanda' && PALETAS.some((p) => p.id === paleta)) el.setAttribute('data-paleta', paleta);
  else el.removeAttribute('data-paleta');
}
