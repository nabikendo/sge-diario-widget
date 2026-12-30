'use strict';
/** Campo de planilha: sempre entre aspas; texto que o Excel leria como fórmula ganha um apóstrofo na frente. */
const campoCsv = (v) => {
  const s = String(v ?? '');
  const seguro = /^[=+\-@\t\r]/.test(s) ? `'${s}` : s;
  return `"${seguro.replace(/"/g, '""')}"`;
};

module.exports = { campoCsv };
