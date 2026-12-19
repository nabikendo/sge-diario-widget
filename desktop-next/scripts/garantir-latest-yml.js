'use strict';
/**
 * Garante o arquivo da atualização automática (electron-updater) ao lado do instalador:
 * latest.yml (Windows, .exe) ou latest-linux.yml (Linux, .deb).
 * O electron-builder costuma gerá-lo; se não gerou (build com --publish never), cria aqui
 * com o mesmo formato: versão, arquivo, sha512 em base64 e tamanho.
 *
 * Uso: node scripts/garantir-latest-yml.js [win|linux]   (padrão: win)
 */
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');

const alvo = process.argv[2] === 'linux' ? 'linux' : 'win';
const pasta = path.join(__dirname, '..', 'release-dist');
const versao = require('../package.json').version;
const nome = alvo === 'linux' ? `SGE-Diario-Desktop-${versao}-amd64.deb` : `SGE-Diario-Desktop-Setup-${versao}.exe`;
const instalador = path.join(pasta, nome);
const destino = path.join(pasta, alvo === 'linux' ? 'latest-linux.yml' : 'latest.yml');

if (!fs.existsSync(instalador)) { console.error(`Instalador não encontrado: ${instalador}`); process.exit(1); }
// Linux: o .deb e o AppImage entram no mesmo latest-linux.yml; o electron-updater escolhe pelo formato instalado.
const appImage = `SGE-Diario-Desktop-${versao}-amd64.AppImage`;
const extras = alvo === 'linux' && fs.existsSync(path.join(pasta, appImage)) ? [appImage] : [];
if (fs.existsSync(destino)) {
  const atual = fs.readFileSync(destino, 'utf8');
  if ([nome, ...extras].every((n) => atual.includes(n))) { console.log(`${path.basename(destino)} já existe.`); process.exit(0); }
}
const hash = (n) => crypto.createHash('sha512').update(fs.readFileSync(path.join(pasta, n))).digest('base64');
const sha512 = hash(nome);
const tamanho = fs.statSync(instalador).size;
fs.writeFileSync(destino, [
  `version: ${versao}`,
  'files:',
  ...[nome, ...extras].flatMap((n) => [`  - url: ${n}`, `    sha512: ${hash(n)}`, `    size: ${fs.statSync(path.join(pasta, n)).size}`]),
  `path: ${nome}`,
  `sha512: ${sha512}`,
  `releaseDate: '${new Date().toISOString()}'`,
  '',
].join('\n'));
console.log(`${path.basename(destino)} criado para ${nome}`);
