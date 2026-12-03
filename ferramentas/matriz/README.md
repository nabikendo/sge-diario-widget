# Matriz de Recomposição

Gera `app/src/main/assets/matriz.json` (e a cópia do computador) a partir dos PDFs da SEDUC-TO.

```
python3 extrair.py arquivo.pdf saida/arquivo.json   # um por PDF (prefixo de 8 caracteres no nome)
python3 montar.py saida                              # junta tudo em matriz.json
```

Ciências da Natureza do Ensino Médio vem de `cn_em_conferida.json` (conferida à mão; os ids já são usados em rascunhos).
Depois copie `matriz.json` para `app/src/main/assets/` e `desktop-next/electron/dados/`.
