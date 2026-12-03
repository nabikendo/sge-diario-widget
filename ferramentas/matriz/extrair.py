"""Extrai as Matrizes de Recomposição da Aprendizagem 2026 (SEDUC-TO) para JSON.

Cada PDF tem tabelas "Habilidade | Descritor | Objetos de Conhecimento", precedidas por uma tabela de
cabeçalho ("Ensino Médio | 1ª Série" ou "Ensino Fundamental - Anos ... | 6° Ano - 1º Bimestre") e por
"Unidade Temática: ...". Uso: python3 extrair.py arquivo.pdf saida.json
"""
import json, re, sys, unicodedata
import pdfplumber

def limpa(t):
    return re.sub(r'\s+', ' ', (t or '').replace('\n', ' ')).strip()

def sem_acento(t):
    return unicodedata.normalize('NFD', t).encode('ascii', 'ignore').decode().upper().strip()

# Componente pelo código BNCC (EF) ou pela área (EM).
EF_COMP = {'MA': 'MATEMATICA', 'LP': 'LINGUA PORTUGUESA', 'CI': 'CIENCIAS', 'GE': 'GEOGRAFIA', 'HI': 'HISTORIA',
           'ER': 'ENSINO RELIGIOSO', 'AR': 'ARTE', 'EF': 'EDUCACAO FISICA', 'LI': 'LINGUA INGLESA'}
AREAS = {'CNT': ['BIOLOGIA', 'FISICA', 'QUIMICA'], 'CHS': ['GEOGRAFIA', 'HISTORIA', 'FILOSOFIA', 'SOCIOLOGIA'],
         'LGG': ['ARTE', 'EDUCACAO FISICA', 'LINGUA INGLESA']}
MARCAS = re.compile(r'(EDUCAÇÃO FÍSICA|LÍNGUA INGLESA|LÍNGUA PORTUGUESA|BIOLOGIA|FÍSICA|QUÍMICA|GEOGRAFIA|HISTÓRIA|FILOSOFIA|SOCIOLOGIA|ARTES|ARTE|INGLÊS)(?=\s*[-–:➔●•]|\s+[A-ZÁÉÍÓÚÂÊÔÃÕÇ➔●•])')
CANON = {'ARTES': 'ARTE', 'INGLES': 'LINGUA INGLESA'}
INICIO = re.compile(r'\(\s*E[FM]\d{2}[A-Z]{2,3}\d{2,4}[A-Z]?\s*\)\s*(?=[A-ZÁÉÍÓÚÂÊÔ])')

def cabe(h):
    """Descarta códigos de outra etapa/ano (exemplos dos anexos)."""
    c = h['codigo']
    if not h['serie']:
        return False
    if h['etapa'] == 'EM':
        return c.startswith('EM')
    if not c.startswith('EF'):
        return False
    ano = int(h['serie'][0])
    a, b = int(c[2]), int(c[3])
    if a == 0:
        return b == ano
    return a <= ano <= b if b else a == ano

CODIGO = re.compile(r'^\(?\s*(E[FM]\d{2}[A-Z]{2,3}\d{2,4}[A-Z]?)\s*\)?')

def itens(texto):
    partes = re.split(r'\s*(?:➔|●|•|;|\s-\s(?=[A-ZÁÉÍÓÚ]))\s*', texto)
    out = []
    for p in partes:
        p = p.strip(' .;:-–')
        if len(p) > 2 and p not in out:
            out.append(p)
    return out

def objetos_por_componente(codigo, texto, redacao):
    if codigo.startswith('EF'):
        sigla = re.match(r'EF\d{2}([A-Z]{2})', codigo).group(1)
        return {EF_COMP.get(sigla, sigla): itens(texto)}
    if 'MAT' in codigo[4:7]:
        return {'MATEMATICA': itens(texto)}
    if codigo[4:6] == 'LP':
        return {'REDACAO' if redacao else 'LINGUA PORTUGUESA': itens(texto)}
    area = next((a for a in AREAS if codigo[4:4 + len(a)] == a), None)
    marcas = list(MARCAS.finditer(texto))
    if not marcas:
        return {c: itens(texto) for c in (AREAS.get(area) or ['GERAL'])}
    r = {}
    for i, m in enumerate(marcas):
        fim = marcas[i + 1].start() if i + 1 < len(marcas) else len(texto)
        chave = CANON.get(sem_acento(m.group(1)), sem_acento(m.group(1)))
        r.setdefault(chave, [])
        for it in itens(texto[m.end():fim]):
            if it not in r[chave]:
                r[chave].append(it)
    return {k: v for k, v in r.items() if v}

def serie_de(cel):
    t = limpa(cel)
    m = re.search(r'([123])\s*ª\s*s[ée]rie', t, re.I)
    if m:
        return 'EM', f'{m.group(1)}ª', None if not re.search(r'(\d)º\s*Bimestre', t) else int(re.search(r'(\d)º\s*Bimestre', t).group(1))
    m = re.search(r'(\d)\s*[°º]\s*ano', t, re.I)
    if m:
        b = re.search(r'(\d)\s*[°º]\s*Bimestre', t, re.I)
        return 'EF', f'{m.group(1)}º ano', int(b.group(1)) if b else None
    return None

def extrair(caminho):
    redacao = 'redacao' in caminho
    habs = []
    etapa = serie = bimestre = None
    unidade = ''
    fresca = False
    ultimo = None
    with pdfplumber.open(caminho) as pdf:
        for pagina in pdf.pages:
            for tabela in pagina.extract_tables():
                for linha in tabela:
                    cel = [c or '' for c in linha]
                    a = limpa(cel[0])
                    if a.startswith('Ensino') and len(cel) > 1:
                        s = serie_de(' '.join(cel[1:]))
                        if s:
                            etapa, serie, bimestre = s
                        ultimo = None
                        continue
                    if a.lower().startswith('unidade temática') or a.lower().startswith('unidade tematica'):
                        unidade = limpa(a.split(':', 1)[1] if ':' in a else '')
                        fresca = True
                        continue
                    if a.lower().startswith('habilidade') and len(cel) > 1:
                        if not fresca:
                            unidade = ''
                        fresca = False
                        continue
                    if a.lower().startswith('habilidade') or a.lower().startswith('sugestões') or a.lower().startswith('sugestoes'):
                        if a.lower().startswith('sugest'):
                            ultimo = None
                        continue
                    if a.startswith('Prévia') or a.startswith('Previa'):
                        a = a[[m.start() for m in INICIO.finditer(a)][-1]:] if list(INICIO.finditer(a)) else a
                    inicios = [m.start() for m in INICIO.finditer(a)]
                    if inicios and inicios[0] == 0 and len(cel) >= 3:
                        objetos_txt = limpa(cel[-1]) or limpa(cel[-2] if len(cel) > 3 else '')
                        pedacos = [a[i:j] for i, j in zip(inicios, inicios[1:] + [len(a)])]
                        for pedaco in pedacos:
                            m = CODIGO.match(pedaco)
                            codigo = m.group(1)
                            texto = limpa(pedaco[m.end():])
                            obs = None
                            if 'Observação:' in texto:
                                texto, obs = [limpa(x) for x in texto.split('Observação:', 1)]
                            h = {'codigo': codigo, 'etapa': etapa or ('EM' if codigo.startswith('EM') else 'EF'), 'serie': serie,
                                 'bimestre': bimestre, 'unidadeTematica': unidade, 'texto': texto, 'observacao': obs,
                                 '_objetos': objetos_txt, '_tabela': id(tabela)}
                            habs.append(h)
                            ultimo = h
                    elif ultimo is not None and len(cel) >= 3 and limpa(cel[-1]) and not a.lower().startswith('sugest'):
                        # Linha que continua na página seguinte: só os objetos.
                        ultimo['_objetos'] += ' ' + limpa(cel[-1])
    # Habilidades agrupadas numa célula só herdam os objetos da vizinha na mesma tabela.
    for i, h in enumerate(habs):
        if not h['_objetos']:
            viz = [x for x in habs[i - 1::-1] if x['serie'] == h['serie'] and x['_objetos']][:1] or \
                  [x for x in habs[i + 1:] if x['serie'] == h['serie'] and x['_objetos']][:1]
            if viz:
                h['_objetos'] = viz[0]['_objetos']
    habs = [h for h in habs if cabe(h)]
    unicos = {}
    for h in habs:
        h.pop('_tabela')
        k = (h['codigo'], h['serie'], h['bimestre'], h['texto'][:60], h['_objetos'][:80])
        if k in unicos:
            if h['_objetos'] and h['_objetos'] not in unicos[k]['_objetos']:
                unicos[k]['_objetos'] += ' ' + h['_objetos']
        else:
            unicos[k] = h
    habs = list(unicos.values())
    for h in habs:
        h['objetos'] = objetos_por_componente(h['codigo'], h.pop('_objetos'), redacao)
    # Exemplos soltos dos anexos (um único código de outro componente) saem.
    import collections
    cont = collections.Counter(k for h in habs for k in h['objetos'])
    return [h for h in habs if not all(cont[k] <= 2 for k in h['objetos'])]

if __name__ == '__main__':
    r = extrair(sys.argv[1])
    json.dump(r, open(sys.argv[2], 'w'), ensure_ascii=False)
    print(sys.argv[1].split('/')[-1][:8], len(r))
