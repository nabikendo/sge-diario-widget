'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { gerarBitmap, gerarModeloMac } = require('../electron/iconeContador');

const TAM = 32;
// Bitmap BGRA: cada pixel ocupa 4 bytes na ordem B, G, R, A.
const pixel = (buf, x, y) => { const i = (y * TAM + x) * 4; return { b: buf[i], g: buf[i + 1], r: buf[i + 2], a: buf[i + 3] }; };
const branco = (p) => p.r === 255 && p.g === 255 && p.b === 255 && p.a === 255;

test('ícone com pendências: fundo vermelho e o número em branco no centro', () => {
  const buf = gerarBitmap(3, TAM);
  assert.equal(buf.length, TAM * TAM * 4);
  const fundo = pixel(buf, 2, 16); // dentro do círculo, fora do dígito
  assert.deepEqual([fundo.r, fundo.g, fundo.b, fundo.a], [0xe0, 0x57, 0x4f, 255]);
  assert.ok(branco(pixel(buf, 10, 6)), 'o canto superior do "3" deveria estar em branco');
  assert.equal(pixel(buf, 0, 0).a, 0, 'o canto fora do círculo deveria ser transparente');
});

test('ícone em dia: fundo lavanda com um visto branco, sem número', () => {
  const buf = gerarBitmap(0, TAM);
  const fundo = pixel(buf, 2, 16);
  assert.deepEqual([fundo.r, fundo.g, fundo.b], [0x6b, 0x54, 0xee]);
  assert.ok(branco(pixel(buf, 8, 16)), 'o visto deveria aparecer em branco');
});

test('contador acima de 99 vira "99+" sem estourar o desenho', () => {
  const buf = gerarBitmap(150, TAM);
  assert.equal(buf.length, TAM * TAM * 4);
  assert.ok([...buf].some((_, i) => i % 4 === 3 && buf[i] === 255), 'nada foi desenhado');
});

test('modelo do Mac: só a transparência muda (anel e ponto central opacos, miolo vazado)', () => {
  const buf = gerarModeloMac(TAM);
  assert.equal(buf.length, TAM * TAM * 4);
  for (let i = 0; i < buf.length; i += 4) {
    assert.deepEqual([buf[i], buf[i + 1], buf[i + 2]], [0, 0, 0], 'o modelo deve ser preto; o macOS pinta a cor');
  }
  assert.equal(pixel(buf, 16, 16).a, 255, 'o ponto central deveria estar opaco');
  assert.equal(pixel(buf, 28, 16).a, 255, 'o anel deveria estar opaco');
  assert.equal(pixel(buf, 16, 23).a, 0, 'o miolo entre o ponto e o anel deveria ser vazado');
  assert.equal(pixel(buf, 0, 0).a, 0, 'o canto deveria ser transparente');
});
