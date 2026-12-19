'use strict';
/**
 * Parsing puro (sem rede): porta de trechos de `SgeReadClient.kt` / `SgeParsing`.
 * Jsoup → cheerio: os seletores CSS são os mesmos, então a tradução é quase linha a linha.
 * Datas circulam como texto ISO (AAAA-MM-DD): comparar strings ISO equivale a comparar datas.
 *
 * Separado por assunto em `./parsing/`: base (texto/datas), turmas (turmas e horário),
 * conteudos (Conteúdo Aplicado e habilidades), frequencia (diário e planos) e periodos.
 */
module.exports = {
  ...require('./parsing/base'),
  ...require('./parsing/turmas'),
  ...require('./parsing/conteudos'),
  ...require('./parsing/frequencia'),
  ...require('./parsing/periodos'),
};
