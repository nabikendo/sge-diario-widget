import json, glob, collections
AREA = {'0306d5aa':'Matemática','6d2c1683':'Matemática','2bb74959':'Matemática',
        '08949724':'Ciências Humanas','ca52b6d9':'Ciências Humanas','b823c8f4':'Ciências Humanas',
        '4f848a87':'Linguagens','5cb7f296':'Linguagens','272d555b':'Linguagens','fb688bbe':'Língua Portuguesa','6851255f':'Redação',
        '87979bf9':'Ciências da Natureza','67426acc':'Ciências da Natureza','ef849a93':'Ciências da Natureza'}
import os, sys
AQUI = os.path.dirname(os.path.abspath(__file__))
cn = json.load(open(os.path.join(AQUI, 'cn_em_conferida.json')))['habilidades']
saida = []
for h in cn:   # Ciências da Natureza EM: mantém a versão conferida à mão (ids já usados em rascunhos).
    h = dict(h); h['etapa'] = 'EM'; h['area'] = 'Ciências da Natureza'; saida.append(h)
cont = collections.Counter()
for f in sorted(glob.glob(os.path.join(sys.argv[1] if len(sys.argv) > 1 else 'json5', '*.json'))):
    n = f.split('/')[-1][:8]
    if n == 'ef849a93': continue
    for h in [x for x in json.load(open(f)) if any(x['objetos'].values())]:
        chave = h['serie'][0] + '-' + h['codigo']
        cont[chave] += 1
        u = h['unidadeTematica'].rstrip('.').strip()
        saida.append({'id': f"{chave}-{cont[chave]}", 'etapa': h['etapa'], 'serie': h['serie'], 'area': AREA[n],
                      'bimestre': h['bimestre'], 'codigo': h['codigo'], 'unidadeTematica': u, 'texto': h['texto'],
                      'observacao': h['observacao'], 'objetos': h['objetos']})
ordem = lambda h: (h['etapa'] != 'EF', int(h['serie'][0]), h['area'], h.get('bimestre') or 0)
saida.sort(key=ordem)
raiz = {'fonte': 'Matrizes de Recomposição das Aprendizagens 2026 (SEDUC-TO) - Ensino Fundamental e Ensino Médio, todas as áreas',
        'habilidades': saida}
s = json.dumps(raiz, ensure_ascii=False, separators=(',', ':'))
open('matriz.json', 'w').write(s)
print(len(saida), len(s)//1024, 'KB')
print(collections.Counter((h['etapa'], h['serie']) for h in saida))
print(collections.Counter(k for h in saida for k in h['objetos']))
