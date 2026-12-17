/**
 * Gera os ícones do computador a partir do desenho mestre (assets/icone/icone.svg):
 *   assets/sge-diario-mac.png   1024 px, com a margem e a sombra suave que o macOS espera
 *   assets/sge-diario.png       256 px, para o Linux
 *   assets/sge-diario.ico       16 a 256 px, para o Windows (precisa do ImageMagick: `convert`)
 *   assets/icone/icone-512.png  512 px, para a Play Store
 *   src/assets/marca.svg        a marca da primeira tela
 * Os ícones pequenos (16 a 48 px) usam uma versão simplificada (só a lente com o visto), porque a lista não aparece em tamanho pequeno.
 * Uso: node scripts/gerar-icones.mjs   (PW_CHROMIUM=/caminho/do/chromium usa um navegador já instalado)
 */
import { chromium } from 'playwright';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const raiz = path.join(path.dirname(fileURLToPath(import.meta.url)), '..');
const mestre = fs.readFileSync(path.join(raiz, 'assets/icone/icone.svg'), 'utf8');
const defs = /<defs>[\s\S]*?<\/defs>/.exec(mestre)[0];

/** Sem margem nem sombra: o ícone encosta nas bordas (Linux, Windows, Play Store e a marca do app). */
const justo = mestre.replace('viewBox="0 0 1024 1024"', 'viewBox="100 100 824 824"').replace(/\s*<rect id="sombra-corpo"[^>]*\/>/, '');

/** Tamanhos pequenos: o corpo azul com a lente e o visto grandes, sem a lista. */
const simples = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="100 100 824 824">${defs}
  <g clip-path="url(#corpo)">
    <rect x="100" y="100" width="824" height="824" fill="url(#fundo)"/>
    <rect x="100" y="100" width="824" height="824" fill="url(#luz)"/>
    <circle cx="512" cy="540" r="250" fill="#0A3C9E" opacity="0.3" filter="url(#sombra)"/>
    <circle cx="512" cy="512" r="250" fill="url(#lente)"/>
    <circle cx="512" cy="512" r="246" fill="none" stroke="url(#borda)" stroke-width="10"/>
    <path d="M392 520l92 92 156-184" fill="none" stroke="#0E4BC0" stroke-width="76" stroke-linecap="round" stroke-linejoin="round"/>
  </g></svg>`;

const navegador = await chromium.launch({ executablePath: process.env.PW_CHROMIUM || undefined, args: ['--no-sandbox'] });
async function png(svg, tamanho, destino) {
  const p = await navegador.newPage({ viewport: { width: tamanho, height: tamanho } });
  await p.setContent(`<body style="margin:0;background:transparent">${svg.replace('<svg ', `<svg width="${tamanho}" height="${tamanho}" `)}</body>`);
  await p.screenshot({ path: destino, omitBackground: true });
  await p.close();
}

const assets = path.join(raiz, 'assets');
await png(mestre, 1024, path.join(assets, 'sge-diario-mac.png'));
await png(justo, 256, path.join(assets, 'sge-diario.png'));
await png(justo, 512, path.join(assets, 'icone/icone-512.png'));
const tmp = fs.mkdtempSync(path.join(raiz, '.icones-'));
const lista = [];
for (const t of [16, 24, 32, 48, 64, 128, 256]) {
  const destino = path.join(tmp, `${t}.png`);
  await png(t <= 48 ? simples : justo, t, destino);
  lista.push(destino);
}
execFileSync('convert', [...lista, path.join(assets, 'sge-diario.ico')]);
fs.rmSync(tmp, { recursive: true });
fs.mkdirSync(path.join(raiz, 'src/assets'), { recursive: true });
fs.writeFileSync(path.join(raiz, 'src/assets/marca.svg'), justo.replace(/\n\s*/g, ' '));
await navegador.close();
console.log('Ícones gerados.');
