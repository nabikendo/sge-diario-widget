// Marca o <html> com a classe "oled" quando o tema escolhido é o escuro OLED (preto puro).
export function aplicarTema(tema) {
  document.documentElement.classList.toggle('oled', tema === 'oled');
}
