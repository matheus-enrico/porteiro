# Ataca o produto no ar usando os pedidos que os próprios roteiros fizeram: entrada estranha, site de fora, corpo gigante,
# senha errada e, com permissoes.json, a pessoa errada em cada rota. Também conta as consultas que cada pedido faz ao banco.
# Quem chama é scripts/produto.sh, que liga o gravador antes dos roteiros. Só fala com a aplicação que está nesta máquina.
# Uso: python3 -I ataques.py <pasta das gravações> <partes, em JSON>
#
# permissoes.json, obrigatório em projeto com login: quem pode usar cada rota. O que não está aqui e existe no código reprova.
#   {"pessoas": ["ana", "bia", "gil"],
#    "rotas": {"api POST /entrar": "todos",
#              "api GET /relatorio": ["gil"],
#              "api GET /pedidos/{id}": {"pode": ["ana"], "cria": "roteiros/_pedido.sh ana"},
#              "api GET /pedidos": {"pode": ["ana", "bia"], "ve": ["ana"], "cria": "roteiros/_pedido.sh ana"}}}
#   roteiros/_entrar.sh <pessoa> entra como ela e escreve o cabeçalho que a identifica (Authorization ou Cookie).
#   "cria" faz o objeto da pessoa, com o texto de $MARCA dentro, e escreve o id dele na última linha.
#   "ve" é quem pode ver esse objeto na resposta, quando não é todo mundo que pode chamar a rota.
#   "corpo" e "com" (valores dos outros {pedaços} do caminho) só se nenhum roteiro usa a rota.
# aceitos.txt, só o dono escreve: um achado que ele decidiu aceitar.   regra rota => motivo
# "FALHOU" é o que foi visto acontecer. "aviso" pede julgamento: depende de quanto dado o SPEC espera, ou é algo que não deu para conferir.
import bisect, collections, glob, gzip, http.client, json, os, re, secrets, struct, subprocess, sys, time, traceback, urllib.parse, zlib

PASTA, PARTES = sys.argv[1], {p["pasta"]: p for p in json.loads(sys.argv[2])}
FOLGA = float(os.environ.get("DESEMPENHO_FOLGA", "1"))
INVASOR, ASPAS, HTML = "https://invasor.example", "mx'1", "<svg onload=mx1>"
GRANDE = 40 << 20
IDS = re.compile(r"\d+|[0-9a-fA-F]{8}-[0-9a-fA-F-]{27}|[0-9a-fA-F]{16,}|\d{4}-\d\d-\d\d|(?=.*\d)[A-Za-z0-9_-]{20,}")
ESTATICO = re.compile(r"^/_next/|\.(js|css|map|woff2?|ttf|png|jpe?g|gif|svg|ico|webp|avif|txt|webmanifest)$")
DETALHES = re.compile(
    rb"Traceback \(most recent|goroutine \d+ \[|\bat [\w.$<>]+ ?\([^()\n]*:\d+\)|\.(java|cs|rb|py|go|tsx?|m?js):(line )?\d+"
    rb"|SQLSTATE|\bpq: |\bpgx\b|psycopg|\bPG::|org\.(postgresql|springframework|hibernate)|SQLException|ActiveRecord::"
    rb"|syntax error at or near|invalid input syntax for|violates (unique|foreign|not-null|check)|SQLITE_[A-Z]+|You have an error in your SQL"
    rb"|/(home|Users)/\w+/|node:internal|node_modules/|ECONNREFUSED")
SEGREDOS = re.compile(
    rb'"((senha|password|passwd|pwd)(_?hash|_?digest)?|hash_?(da_?)?senha|salt|client_?secret|private_?key|chave_?privada|cvv)"\s*:\s*(?!null|""|false|true)', re.I)
EXPOSTOS = {"/.env": rb"(?m)^\w+=", "/.git/config": rb"\[core\]", "/package.json": rb'"dependencies"', "/actuator/env": rb'"propertySources"',
            "/actuator/beans": rb'"contexts"', "/actuator/configprops": rb'"contexts"', "/debug/pprof/goroutine?debug=1": rb"goroutine profile", "/debug/vars": rb'"memstats"'}
Troca = collections.namedtuple("Troca", "parte metodo alvo cab corpo codigo volta conteudo inicio fim")
Resposta = collections.namedtuple("Resposta", "codigo volta conteudo inicio fim")
achados, avisos, contas, COMECO = {}, {}, collections.Counter(), time.time()
DIARIO = open(os.environ["ATAQUES_DIARIO"], "w", encoding="utf-8") if os.environ.get("ATAQUES_DIARIO") else None  # cada pedido e o que voltou


def achou(regra, rota, texto): achados.setdefault((regra, rota), texto)
def avisa(regra, rota, texto): avisos.setdefault((regra, rota), texto)
def um(cab, nome): return next((v for n, v in cab if n == nome), "")
def curto(b, n=140): return re.sub(r"\s+", " ", (b if isinstance(b, str) else b.decode("utf-8", "replace")))[:n]
def eh_html(r): return um(r.volta, "content-type").startswith("text/html")


# ---- o que o gravador guardou ----
class Fluxo:
    def __init__(self): self.b, self.fins, self.quando = bytearray(), [], []
    def junta(self, t, dados): self.b += dados; self.fins.append(len(self.b)); self.quando.append(t)
    def instante(self, p): return self.quando[min(bisect.bisect_right(self.fins, p), len(self.quando) - 1)]


def mensagem(f, p, resposta, metodo=""):
    """Uma mensagem HTTP a partir do byte p: primeira linha, cabeçalhos, corpo e onde acaba. None se não está inteira."""
    fim = f.b.find(b"\r\n\r\n", p)
    if fim < 0: return None
    linhas = bytes(f.b[p:fim]).decode("latin-1").split("\r\n")
    cab = [(n.strip().lower(), v.strip()) for n, _, v in (l.partition(":") for l in linhas[1:])]
    p, tudo = fim + 4, dict(cab)
    if resposta:
        codigo = int(linhas[0].split(" ")[1])
        if codigo == 101: return None
        if metodo == "HEAD" or codigo in (204, 304) or codigo < 200: return linhas[0], cab, b"", p
    if "chunked" in tudo.get("transfer-encoding", "").lower():
        corpo = bytearray()
        while True:
            q = f.b.find(b"\r\n", p)
            if q < 0: return None
            n, p = int(bytes(f.b[p:q]).split(b";")[0], 16), q + 2
            if n == 0:
                q = f.b.find(b"\r\n", p)
                while q > p: p = q + 2; q = f.b.find(b"\r\n", p)
                return None if q < 0 else (linhas[0], cab, bytes(corpo), q + 2)
            if p + n > len(f.b): return None
            corpo += f.b[p:p + n]; p += n + 2
    if "content-length" in tudo:
        n = int(tudo["content-length"])
        return None if p + n > len(f.b) else (linhas[0], cab, bytes(f.b[p:p + n]), p + n)
    return (linhas[0], cab, bytes(f.b[p:]), len(f.b)) if resposta else (linhas[0], cab, b"", p)


def aberto(cab, corpo):
    try: return {"gzip": gzip.decompress, "deflate": zlib.decompress}.get(um(cab, "content-encoding"), bytes)(corpo)
    except (OSError, zlib.error, EOFError): return b""


def le_gravacoes():
    trocas = []
    for arquivo in glob.glob(PASTA + "/*"):
        parte, ida, volta = os.path.basename(arquivo).rpartition("-")[0], Fluxo(), Fluxo()
        dados, p = open(arquivo, "rb").read(), 0
        while p + 13 <= len(dados):
            t, sentido, n = struct.unpack_from("<dBI", dados, p); p += 13
            if p + n > len(dados): break
            (volta if sentido else ida).junta(t, dados[p:p + n]); p += n
        p = q = 0
        try:
            while pedido := mensagem(ida, p, False):
                metodo, alvo, _ = pedido[0].split(" ", 2)
                r = mensagem(volta, q, True, metodo)
                while r and r[0].split(" ")[1][0] == "1": r = mensagem(volta, r[3], True, metodo)
                if not r: break
                trocas.append(Troca(parte, metodo, alvo, pedido[1], pedido[2], int(r[0].split(" ")[1]), r[1], aberto(r[1], r[2]),
                                    ida.instante(p), volta.instante(r[3] - 1)))
                p, q = pedido[3], r[3]
        except (ValueError, IndexError): contas["ilegíveis"] += 1
    return sorted(trocas, key=lambda t: t.inicio)


# ---- as rotas ----
def padrao(caminho):
    pedacos = ["" if s == "{$}" else ".+" if s.endswith("...}") else "[^/]+" if s.startswith("{") else re.escape(s) for s in caminho.split("/")]
    return re.compile("/".join(pedacos))


def conhece(parte, rotas):
    PARTES[parte]["conhecidas"] = sorted(({"rota": r, "metodo": r.split(" ")[0], "padrao": padrao(r.split(" ", 1)[1])} for r in rotas), key=lambda r: r["rota"].count("{"))


def nome_da_rota(t):
    """Como a rota se chama: "api GET /pedidos/{id}". As ações do Next.js dividem o endereço da página: ganham o número e os campos."""
    parte, metodo, caminho = t.parte, t.metodo, urllib.parse.urlsplit(t.alvo).path
    if acao := um(t.cab, "next-action"):
        nomes = [re.sub(r"^_\d+_", "", n) for n, _, _ in partes_do_formulario(t)]
        return f"{parte} {metodo} {'/'.join('{}' if IDS.fullmatch(s) else s for s in caminho.split('/'))} [ação {acao[-6:]}{': ' + ', '.join(nomes) if nomes else ''}]"
    for r in PARTES[parte]["conhecidas"]:
        if r["metodo"] in (metodo, "ANY") and r["padrao"].fullmatch(caminho): return f"{parte} {r['rota']}"
    return f"{parte} {metodo} " + "/".join("{}" if IDS.fullmatch(s) else s for s in caminho.split("/"))


def sem_nomes(rota): return re.sub(r"\{[^}]*\}", "{}", rota)


# ---- pedidos ----
FORA = {"host", "connection", "content-length", "transfer-encoding", "accept-encoding", "if-none-match", "if-modified-since", "expect",
        "rsc", "next-url", "next-router-state-tree", "next-router-prefetch", "next-router-segment-prefetch"}


def limpo(cab, sem_login=False): return [(n, v) for n, v in cab if n not in FORA and not (sem_login and n in ("authorization", "cookie"))]


def pede(parte, metodo, alvo, cab=(), corpo=None, gigante=0):
    p, inicio, c = PARTES[parte], time.time(), None
    contas["pedidos"] += 1
    try:
        c = http.client.HTTPConnection("localhost", p["direto"], timeout=30)
        c.putrequest(metodo, alvo, skip_host=True, skip_accept_encoding=True)
        c.putheader("Host", f"localhost:{p['oficial']}")
        for n, v in cab: c.putheader(n, v)
        if corpo is not None: c.putheader("Content-Length", str(len(corpo) + gigante))
        c.endheaders()
        try:
            if gigante:
                meio = corpo.index(b"@@")
                c.send(corpo[:meio])
                for _ in range(gigante >> 20): c.send(b"x" * (1 << 20))
                c.send(corpo[meio:])
            elif corpo: c.send(corpo)
        except OSError:  # recusou no meio: a resposta pode já ter chegado
            if gigante: return Resposta(0, [], b"", inicio, time.time())
        tomada, r, lido = c.sock, c.getresponse(), bytearray()
        volta = [(n.lower(), v) for n, v in r.getheaders()]
        # Uma resposta que nunca acaba (avisos ao vivo) não pode prender a conferência: leio só o primeiro pedaço.
        if ao_vivo := um(volta, "content-type").startswith("text/event-stream"): tomada.settimeout(1)
        try:
            while len(lido) < GRANDE and time.time() < inicio + 40 and (x := r.read1(1 << 16)):
                lido += x
                if ao_vivo: break
        except OSError: pass
        return Resposta(r.status, volta, bytes(lido), inicio, time.time())
    except (OSError, http.client.HTTPException): return Resposta(0, [], b"", inicio, time.time())
    finally:
        if c: c.close()
        if DIARIO and gigante: print("-", f"{(time.time() - inicio) * 1000:.0f}ms", f"{parte} {metodo} {alvo}", "corpo de 40 MB", sep="\t", file=DIARIO)


# ---- o banco ----
def docker(*args, entrada=None): return subprocess.run(["docker", *args], capture_output=True, text=True, input=entrada, errors="replace")
def psql(banco, sql): return docker("exec", "-i", "esteira-postgres", "psql", "-h", "127.0.0.1", "-U", "postgres", "-AtF\t", "-d", banco, entrada=sql).stdout.splitlines()


def consultas(desde):
    """As consultas que as partes fizeram desde o instante, em qualquer dos bancos: (instante, texto)."""
    feitas = []
    for p in PARTES.values():
        banco = p["banco"]
        if "postgres" in p["usa"]:
            r = docker("logs", "--since", f"{desde - 1:.3f}", "esteira-postgres")
            for quando, de, texto in re.findall(r"(?m)^(\d+\.\d+)\|([^|]*)\|(.*(?:\n\t.*)*)", r.stderr + "\n" + r.stdout):
                m = re.match(r"(?s)\s*(?:LOG:\s+(?:execute [^:]*|statement)|STATEMENT):\s*(.*)", texto)
                if de == banco and m and float(quando) >= desde: feitas.append((float(quando), m[1].replace("\n\t", "\n")))
        if "mysql" in p["usa"]:
            sql = ("SELECT UNIX_TIMESTAMP(g.event_time), REPLACE(REPLACE(CONVERT(g.argument USING utf8mb4), '\\n', ' '), '\\t', ' ') FROM mysql.general_log g"
                   f" JOIN information_schema.processlist c ON c.id = g.thread_id AND c.db = '{banco}' WHERE g.command_type IN ('Query', 'Execute')")
            for linha in docker("exec", "-i", "esteira-mysql", "mysql", "-h", "127.0.0.1", "-Nr", entrada=sql).stdout.splitlines():
                quando, _, texto = linha.partition("\t")
                if float(quando) >= desde: feitas.append((float(quando), texto))
        if "mongodb" in p["usa"]:
            js = "db.system.profile.find({ts: {$gte: new Date(%d)}}).forEach(p => { const f = p.command?.filter ?? p.command?.q ?? {}; print([+p.ts / 1000, p.op == 'query' ? 'SELECT' : p.op, p.ns, Object.keys(f).sort().join(',')].join('\\t')) })" % (desde * 1000)
            for linha in docker("exec", "esteira-mongodb", "mongosh", "--quiet", banco, "--eval", js).stdout.splitlines():
                quando, _, texto = linha.partition("\t")
                if re.fullmatch(r"\d+(\.\d+)?", quando) and "system.profile" not in texto: feitas.append((float(quando), texto.replace("\t", " ")))
    return sorted(feitas)


LEITURA = re.compile(r"\s*(SELECT|WITH)\b", re.I)


def forma(sql):
    sql = re.sub(r"/\*.*?\*/|--[^\n]*", " ", sql, flags=re.S)
    sql = re.sub(r"'(?:[^']|'')*'|\$\d+|\b\d+(\.\d+)?\b", "?", sql)
    return re.sub(r"\s+", " ", re.sub(r"\(\s*\?(\s*,\s*\?)*\s*\)", "(?)", sql)).strip()


def repetida(feitas, de, ate):
    vezes = collections.Counter(forma(s) for t, s in feitas if de - .002 <= t <= ate + .002 and LEITURA.match(s))
    return vezes.most_common(1)[0] if vezes else ("", 0)


def conta_consultas(trocas):
    """A mesma consulta muitas vezes num pedido só: com 10 linhas não se nota, com 10 mil a tela trava."""
    feitas = consultas(trocas[0].inicio) if trocas else []
    paginas = [t for t in trocas if t.metodo == "GET" and t.codigo < 400 and not ESTATICO.search(urllib.parse.urlsplit(t.alvo).path)]
    piores = {}
    for t in paginas:
        rota = nome_da_rota(t)
        sql, vezes = repetida(feitas, t.inicio, t.fim)
        if vezes >= 5 and vezes > piores.get(rota, (0,))[0]: piores[rota] = (vezes, sql, t)
        # Uma página que chama outra parte uma vez por item tem o mesmo defeito, pela rede.
        dentro = collections.Counter(nome_da_rota(u) for u in trocas if u.parte != t.parte and t.inicio <= u.inicio and u.fim <= t.fim)
        if dentro and (mais := dentro.most_common(1)[0])[1] >= 5:
            achou("consultas", rota, f"um pedido só chamou {mais[0]} {mais[1]} vezes. Peça tudo de uma vez.")
    for rota, (vezes, sql, t) in piores.items():
        juntos = any(u is not t and u.parte == t.parte and u.inicio < t.fim + .01 and u.fim > t.inicio - .01 for u in trocas)
        if juntos:  # outro pedido rodava quase na mesma hora: repito este sozinho para ter certeza
            time.sleep(.02); r = pede(t.parte, "GET", t.alvo, limpo(t.cab)); time.sleep(.3)
            sql, vezes = repetida(consultas(r.inicio - .01), r.inicio, r.fim)
        if vezes >= 5: achou("consultas", rota, f"a mesma consulta rodou {vezes} vezes num pedido só: {curto(sql)}. Busque tudo numa consulta (JOIN ou IN).")
    contas["consultas"] = len(feitas)


def cresce_com_os_dados(modelos, credencial):
    """Olha cada leitura, repete os cadastros dos roteiros algumas vezes e olha de novo: o que cresceu junto não aguenta volume."""
    if not any(set(p["usa"]) & {"postgres", "mysql", "mongodb"} for p in PARTES.values()): return
    def mede():  # rota -> (as consultas que ela fez, o tamanho da maior lista da resposta)
        vistas = []
        for rota, t in modelos.items():
            if t.metodo != "GET" or t.codigo >= 300: continue
            vistas.append((rota, pede(t.parte, "GET", t.alvo, credencial(rota, limpo(t.cab))))); time.sleep(.01)  # o banco marca a hora em milésimos
        time.sleep(.3)
        feitas = [c for c in consultas(vistas[0][1].inicio - .01) if LEITURA.match(c[1])] if vistas else []
        return {rota: ([s for q, s in feitas if r.inicio - .003 <= q <= r.fim + .003], maior_lista(r)) for rota, r in vistas}
    antes = mede()
    for rota, (sqls, _) in antes.items(): busca_sem_indice(rota, PARTES[modelos[rota].parte], set(sqls))
    for rota, t in modelos.items():
        if t.metodo != "POST" or t.codigo >= 300 or re.search(rb"senha|password", t.corpo): continue
        for _ in range(12): pede(t.parte, "POST", t.alvo, credencial(rota, limpo(t.cab)), t.corpo)
    for rota, (sqls, tamanho) in mede().items():
        eram = collections.Counter(map(forma, antes[rota][0]))
        for sql, vezes in collections.Counter(map(forma, sqls)).items():
            if vezes >= 5 and vezes - eram[sql] >= 5:
                achou("consultas", rota, f"com 12 cadastros a mais, a mesma consulta passou de {eram[sql]} para {vezes} vezes num pedido só: {curto(sql)}. Busque tudo numa consulta (JOIN ou IN).")
        if tamanho - antes[rota][1] >= 12 and sqls and not any(re.search(r"\b(LIMIT|FETCH (FIRST|NEXT))\b", s, re.I) for s in sqls):
            avisa("lista", rota, "a lista cresce junto com os cadastros e a consulta não tem limite: com 10 mil itens, cada visita lê e baixa tudo. Se o SPEC espera tanto, devolva por páginas.")


def maior_lista(r):
    """Quantos itens tem a maior lista de uma resposta em JSON."""
    try: v = json.loads(r.conteudo)
    except ValueError: return 0
    return max([len(x) for x in [v, *(v.values() if isinstance(v, dict) else [])] if isinstance(x, list)], default=0)


def busca_sem_indice(rota, p, sqls):
    """Com a leitura da tabela inteira proibida, o PostgreSQL usa qualquer índice que sirva. Sobrou um filtro por igualdade fora dele? Nenhum serve."""
    if "postgres" not in p["usa"]: return
    for sql in sorted(sqls):
        if ";" in sql.strip().rstrip(";"): continue
        saida = "\n".join(psql(p["banco"], f"SET enable_seqscan = off; EXPLAIN (GENERIC_PLAN, FORMAT JSON) {sql}"))
        if "[" not in saida: continue
        nos = [x["Plan"] for x in json.loads(saida[saida.index("["):])]
        for no in nos:
            nos += no.get("Plans", [])
            coluna = re.search(r"\(?(\w+)\)?(?:::\w+)? = (?:\$\d+|ANY|'|\d)", no.get("Filter", ""))
            if coluna and not no.get("Relation Name", "pg_").startswith("pg_") and "Index Cond" not in no and "Recheck Cond" not in no:
                avisa("indice", rota, f"procura em {no['Relation Name']} por {coluna[1]} e nenhum índice serve: cada pedido lê a tabela inteira. Se ela cresce, CREATE INDEX ON {no['Relation Name']} ({coluna[1]}).")


def chaves_sem_indice():
    for p in PARTES.values():
        if "postgres" not in p["usa"]: continue
        for linha in psql(p["banco"], """SELECT c.conrelid::regclass, string_agg(a.attname, ', ' ORDER BY k.n) FROM pg_constraint c
            CROSS JOIN unnest(c.conkey) WITH ORDINALITY k(coluna, n) JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.coluna
            WHERE c.contype = 'f' AND NOT EXISTS (SELECT 1 FROM pg_index i WHERE i.indrelid = c.conrelid AND i.indpred IS NULL
              AND (string_to_array(i.indkey::text, ' ')::int2[])[1:cardinality(c.conkey)] @> c.conkey) GROUP BY c.oid, c.conrelid"""):
            tabela, colunas = linha.split("\t")
            achou("indice", f"{p['pasta']} {tabela}", f"a chave estrangeira ({colunas}) não tem índice: juntar e apagar leem a tabela inteira. CREATE INDEX ON {tabela} ({colunas}).")


# ---- o que se vê só de olhar as respostas ----
def olha(rota, t, oque=""):
    prova = f"{oque}: " if oque else ""
    if t.codigo >= 400 and (m := DETALHES.search(t.conteudo)):
        achou("detalhe", rota, f"{prova}o erro mostra detalhe interno: \"{curto(t.conteudo[max(0, m.start() - 40):m.end() + 60])}\". Mostre uma mensagem simples e guarde o resto no log.")
    if t.codigo < 400 and "json" in um(t.volta, "content-type") and (m := SEGREDOS.search(t.conteudo)):
        achou("segredo", rota, f"{prova}a resposta traz o campo {m[1].decode()}. Devolva só os campos que a tela usa.")
    if 200 <= t.codigo < 300 and eh_html(t):
        politica = um(t.volta, "content-security-policy")
        falta = [n for n, tem in (("X-Content-Type-Options: nosniff (impede que um arquivo enviado seja lido como script)", um(t.volta, "x-content-type-options")),
                                  ("Content-Security-Policy com frame-ancestors (impede que outro site ponha a página dentro dele e engane quem clica)", "frame-ancestors" in politica or um(t.volta, "x-frame-options"))) if not tem]
        if falta: achou("cabecalhos", rota.split(" ")[0], f"as páginas saem sem {' nem '.join(falta)}.")
    for n, v in t.volta:
        if n != "set-cookie": continue
        nome, _, resto = v.partition("="); valor, *ligados = [x.strip() for x in resto.split(";")]
        ligados = {x.split("=")[0].lower(): x for x in ligados}
        if not valor or ligados.get("max-age", "").endswith("=0") or re.search("csrf|xsrf", nome, re.I): continue
        if not re.search(r"sess|sid$|token|auth|jwt|login", nome, re.I) and not re.fullmatch(r"[\w.%+/=-]{32,}", valor): continue
        falta = [x for x in ("HttpOnly", "Secure", "SameSite") if x.lower() not in ligados]
        if falta: achou("cookie", rota, f"o cookie {nome} sai sem {', '.join(falta)}: um script da página ou outro site consegue usá-lo.")


# ---- entradas estranhas ----
TEXTOS = [("vazio", ""), ("com aspas", ASPAS), ("com HTML", HTML), ("com letras", "abc"), ("negativo", "-1"), ("com 20 noves", "9" * 20), ("com 100 mil letras", "x" * 100_000)]


def trocas_json(v):
    if isinstance(v, str): return [("vazio", ""), ("com aspas", ASPAS), ("com HTML", HTML), ("com 100 mil letras", "x" * 100_000), ("nulo", None), ("como número", 7), ("como lista", [])]
    if isinstance(v, bool): return [("como texto", "abc"), ("nulo", None)]
    if isinstance(v, (int, float)): return [("como texto", "abc"), ("com aspas", ASPAS), ("negativo", -1), ("com 20 noves", int("9" * 20)), ("quebrado", 1.5), ("nulo", None)]
    if isinstance(v, list): return [("vazio", []), ("nulo", None), ("como texto", "abc"), ("com um nulo dentro", [None])]
    return [("nulo", None), ("como texto", "abc")]


def campos(v, onde=(), nivel=0):
    itens = v.items() if isinstance(v, dict) else enumerate(v[:1]) if isinstance(v, list) else ()
    for k, x in itens:
        yield (*onde, k), x
        if nivel < 2: yield from campos(x, (*onde, k), nivel + 1)


def com(v, onde, novo):
    copia = json.loads(json.dumps(v)); alvo = copia
    for k in onde[:-1]: alvo = alvo[k]
    if novo is com: del alvo[onde[-1]]
    else: alvo[onde[-1]] = novo
    return json.dumps(copia).encode()


def partes_do_formulario(t):
    """Os campos de texto de um formulário com arquivo: (nome, começo, fim) do valor dentro do corpo."""
    m = re.search(r'boundary="?([^";]+)', um(t.cab, "content-type"))
    if not m: return
    for x in re.finditer(rb'--' + re.escape(m[1].encode()) + rb'\r\n(.*?)\r\n\r\n(.*?)(?=\r\n--)', t.corpo, re.S):
        nome = re.search(rb'name="([^"]*)"', x[1])
        # Os campos do próprio Next.js são dele: mexer ali testa o framework, e não o projeto.
        if nome and b"filename=" not in x[1] and not re.match(rb"\$|\d+$|\d+_\$", nome[1]): yield nome[1].decode("utf-8", "replace"), x.start(2), x.end(2)


def entradas(t, rota):
    """Variações de um pedido que deu certo: (o que mudou, alvo, corpo)."""
    u = urllib.parse.urlsplit(t.alvo)
    molde, caminho = rota.split(" ")[2].split("/"), u.path.split("/")
    pergunta = [(k, v) for k, v in urllib.parse.parse_qsl(u.query, keep_blank_values=True) if k != "_rsc"]
    monta = lambda c, q: "/".join(c) + ("?" + urllib.parse.urlencode(q) if q else "")
    for i, s in enumerate(molde):
        if s.startswith("{") and i < len(caminho):
            for nome, v in [(n, v) for n, v in TEXTOS if v and len(v) < 1000] + [("zero", "0")]:
                yield f"{s} {nome}", monta([*caminho[:i], urllib.parse.quote(v, safe=""), *caminho[i + 1:]], pergunta), t.corpo
    for i, (k, _) in enumerate(pergunta[:8]):
        for nome, v in TEXTOS:
            if len(v) < 1000: yield f"?{k}= {nome}", monta(caminho, [*pergunta[:i], (k, v), *pergunta[i + 1:]]), t.corpo
        yield f"sem ?{k}=", monta(caminho, pergunta[:i] + pergunta[i + 1:]), t.corpo
    if not t.corpo: return
    alvo, tipo = monta(caminho, pergunta), um(t.cab, "content-type")
    if "json" in tipo or t.corpo[:1] in b"{[":
        try: v = json.loads(t.corpo)
        except ValueError: return
        if "next-action" in dict(t.cab):  # os tipos quem confere é o Next.js: mudo só o valor
            for onde, x in list(campos(v))[:12]:
                if not isinstance(x, (str, int, float)) or isinstance(x, bool) or str(x).startswith("$"): continue
                for como, novo in trocas_json(x):
                    if isinstance(novo, type(x)): yield f"valor {'.'.join(map(str, onde))} {como}", alvo, com(v, onde, novo)
            return
        yield "JSON cortado no meio", alvo, t.corpo[:-1]
        yield "corpo vazio", alvo, b""
        yield "corpo nulo", alvo, b"null"
        yield "lista no lugar do objeto" if isinstance(v, dict) else "objeto no lugar da lista", alvo, b"[]" if isinstance(v, dict) else b"{}"
        for onde, x in list(campos(v))[:12]:
            nome = ".".join(map(str, onde))
            yield f"sem o campo {nome}", alvo, com(v, onde, com)
            for como, novo in trocas_json(x): yield f"campo {nome} {como}", alvo, com(v, onde, novo)
    elif "x-www-form-urlencoded" in tipo:
        dados = urllib.parse.parse_qsl(t.corpo.decode("utf-8", "replace"), keep_blank_values=True)
        for i, (k, _) in enumerate(dados[:12]):
            yield f"sem o campo {k}", alvo, urllib.parse.urlencode(dados[:i] + dados[i + 1:]).encode()
            for como, novo in TEXTOS: yield f"campo {k} {como}", alvo, urllib.parse.urlencode([*dados[:i], (k, novo), *dados[i + 1:]]).encode()
    elif "multipart/form-data" in tipo:
        for k, a, b in list(partes_do_formulario(t))[:12]:
            for como, novo in TEXTOS: yield f"campo {k} {como}", alvo, t.corpo[:a] + novo.encode() + t.corpo[b:]


def confere(rota, oque, r):
    if DIARIO: print(r.codigo, f"{(r.fim - r.inicio) * 1000:.0f}ms", rota, oque, sep="\t", file=DIARIO)
    olha(rota, r, oque)
    if r.codigo >= 500: achou("entrada", rota, f"{oque}: respondeu {r.codigo}. Entrada errada tem de virar um erro 4xx, com mensagem simples.")
    if r.fim - r.inicio > 5 * FOLGA: achou("lento", rota, f"{oque}: levou {r.fim - r.inicio:.0f} s. Uma entrada estranha não pode prender o servidor.")
    if eh_html(r) and HTML.encode() in r.conteudo: achou("html", rota, f"{oque}: o texto digitado virou HTML na página, então um script digitado por alguém roda no navegador dos outros.")


def ataca(modelos, credencial):
    inicio, janelas, novos = time.time(), [], set()
    ordem = {"GET": 0, "POST": 1, "PUT": 1, "PATCH": 1, "DELETE": 2}
    fila = sorted(modelos.items(), key=lambda m: (bool(re.search("sair|logout|signout|encerrar", m[0])), ordem.get(m[1].metodo, 1)))
    mortos = []
    def uma(rota, t):
        cab = credencial(rota, limpo(t.cab))
        # Repito o pedido como foi. Se nem ele entra, atacar não provaria nada: aviso, em vez de dizer que está tudo bem.
        if t.codigo < 400 and pede(t.parte, t.metodo, t.alvo, cab, t.corpo or None).codigo in (0, 401, 403): mortos.append(rota); return
        if t.metodo == "GET":
            r = pede(t.parte, "GET", t.alvo, [*(c for c in cab if c[0] not in ("origin", "referer")), ("origin", INVASOR)])
            if um(r.volta, "access-control-allow-origin") == INVASOR and um(r.volta, "access-control-allow-credentials") == "true":
                achou("cors", rota, "qualquer site pode ler esta resposta com o login de quem o visita. Libere só os endereços do projeto (Access-Control-Allow-Origin).")
            u = urllib.parse.urlsplit(t.alvo); pergunta = urllib.parse.parse_qsl(u.query, keep_blank_values=True)
            for k in {k for k, _ in pergunta if re.search(r"url|next|volta|return|redirect|destino|callback", k, re.I)}:
                r = pede(t.parte, "GET", u.path + "?" + urllib.parse.urlencode([(a, INVASOR + "/" if a == k else b) for a, b in pergunta]), cab)
                if um(r.volta, "location").startswith(INVASOR): achou("redireciona", rota, f"?{k}= leva a pessoa para qualquer site. Aceite só caminhos do próprio projeto.")
        for oque, alvo, corpo in entradas(t, rota):
            r = pede(t.parte, t.metodo, alvo, cab, corpo if t.metodo not in ("GET", "HEAD") else None)
            janelas.append((r.inicio, r.fim, rota, oque)); confere(rota, oque, r)
            if "HTML" in oque and t.metodo == "POST" and r.codigo < 400: novos.update(re.findall(rb'"id"\s*:\s*"?([\w-]+)', r.conteudo)[:1])
        contas["rotas"] += 1
    for rota, t in fila:
        if time.time() - COMECO > 150 * FOLGA: avisa("tempo", rota, "não deu tempo de atacar esta rota."); continue
        etapa(rota, uma, rota, t)
    for rota, t in fila:  # o que foi gravado com HTML dentro aparece como HTML em alguma tela?
        if t.metodo != "GET" or not eh_html(t): continue
        molde, pedacos = rota.split(" ")[2].split("/"), urllib.parse.urlsplit(t.alvo).path.split("/")
        alvos = [t.alvo] + ["/".join(n.decode() if m.startswith("{") else s for m, s in zip(molde, pedacos)) for n in novos if rota.count("{") == 1]
        for alvo in alvos: confere(rota, "depois de alguém gravar um texto com HTML", pede(t.parte, "GET", alvo, credencial(rota, limpo(t.cab))))
    for rota, t in fila:
        if not t.corpo or t.metodo == "GET": continue
        try: v = json.loads(t.corpo)
        except ValueError: continue
        # Só conta se ele leu os 40 MB até o fim: quem responde antes não os guardou na memória.
        if isinstance(v, dict) and pede(t.parte, t.metodo, t.alvo, credencial(rota, limpo(t.cab)), json.dumps({**v, "enchimento": "@@"}).encode(), GRANDE).codigo in range(200, 300):
            achou("corpo", rota, "aceitou um pedido de 40 MB. Limite o tamanho do corpo (1 MB sobra para texto): poucos pedidos assim esgotam a memória.")
    time.sleep(.3)
    for quando, sql in consultas(inicio):
        # Quem separa o texto do comando manda mx''1 ou $1. As aspas cruas só chegam assim se o texto foi colado na consulta.
        if ASPAS in sql:
            perto = [(abs((a + b) / 2 - quando), r, o) for a, b, r, o in janelas if "aspas" in o]
            _, rota, oque = min(perto) if perto else (0, "banco", "")
            achou("sql", rota, f"{oque}: o texto digitado entrou dentro do comando do banco: {curto(sql)}. Passe o valor como parâmetro.")
    for parte in PARTES:
        for caminho, sinal in EXPOSTOS.items():
            r = pede(parte, "GET", caminho)
            if r.codigo == 200 and not eh_html(r) and re.search(sinal, r.conteudo): achou("exposto", f"{parte} GET {caminho}", "está aberto para qualquer um.")
    for rota, t in fila:  # por último: pode bloquear a pessoa, que é o certo
        senha = re.search(rb'("?(?:senha|password|passwd|pwd)"?\s*[:=]\s*"?)([^"&,}]+)', t.corpo, re.I)
        if t.metodo != "POST" or not senha or t.codigo >= 400: continue
        tenta = lambda valor: pede(t.parte, "POST", t.alvo, limpo(t.cab, sem_login=True), t.corpo[:senha.start(2)] + valor + t.corpo[senha.end(2):]).codigo
        if tenta(senha[2]) >= 400 or not 400 <= tenta(b"errada") < 500: continue  # não é a rota de entrar
        codigos = {tenta(b"errada%d" % i) for i in range(30)}
        if not codigos & {403, 423, 429}: achou("tentativas", rota, "aceitou 30 senhas erradas seguidas. Depois de umas 10, faça a pessoa esperar (429).")
    for parte in PARTES:
        if not pede(parte, "GET", "/").codigo: achou("caiu", parte, "parou de responder depois dos ataques. O motivo está no log dela.")
    for rota in mortos: avisa("ataques", rota, "não pude atacar, porque nem o pedido certo entrou de novo.")


# ---- quem pode o quê ----
DO_SERVIDOR = re.compile(r"(dono|owner|autor|author|user|usu[aá]rio|pessoa|conta|account|tenant|criado_?por|created_?by)(_?id)?|(is_?)?admin|pape(l|is)|roles?"
                         r"|permiss(ao|oes|ions?)|saldo|balance|pago|paid|aprovad[oa]|approved|verificad[oa]|verified", re.I)


def campos_de_mais(modelos, credencial):
    """Cadastra de novo mandando junto o que só o servidor decide (de quem é, que papel tem, se está pago) e vê se ele aceitou."""
    def objeto(conteudo):
        try: v = json.loads(conteudo)
        except ValueError: return {}
        return v if isinstance(v, dict) else {}
    for rota, t in modelos.items():
        corpo = objeto(t.corpo)
        if t.metodo != "POST" or t.codigo >= 300 or not corpo or re.search(rb"senha|password", t.corpo): continue
        cab, um_so = credencial(rota, limpo(t.cab)), sem_nomes(rota).replace(" POST ", " GET ") + "/{}"
        def cadastra(a_mais):  # o que ficou gravado, visto na resposta ou em GET <a mesma rota>/{id}
            r = pede(t.parte, "POST", t.alvo, cab, json.dumps({**corpo, **a_mais}).encode()); feito = objeto(r.conteudo)
            if r.codigo >= 300 or "id" not in feito or not any(sem_nomes(x) == um_so for x in modelos): return r.codigo, feito
            g = pede(t.parte, "GET", urllib.parse.urlsplit(t.alvo).path + "/" + urllib.parse.quote(str(feito["id"])), [c for c in cab if c[0] != "content-type"])
            return g.codigo, {**feito, **objeto(g.conteudo)}
        codigo, normal = cadastra({})
        for campo, valor in normal.items():
            if codigo >= 300 or campo in corpo or not DO_SERVIDOR.fullmatch(campo) or not isinstance(valor, (str, int, float)): continue
            meu = not valor if isinstance(valor, bool) else valor + 1000 if isinstance(valor, (int, float)) else "mxoutro"
            como, ficou = cadastra({campo: meu})
            if como < 300 and ficou.get(campo) == meu or como in (403, 404):
                achou("campo", rota, f"aceitou o campo {campo}, que só o servidor decide: quem chama escolhe o valor. Leia do pedido só o que a pessoa preenche.")


def acoes_sem_login(modelos, credencial):
    """Toda ação do Next.js é uma rota pública, mesmo que só apareça num botão de quem entrou. Repito cada uma com e sem login e comparo o que ela gravou."""
    escreve = re.compile(r"\s*(WITH\b.*)?(INSERT|UPDATE|DELETE|MERGE|REMOVE)\b", re.I | re.S)
    com_banco = any(set(p["usa"]) & {"postgres", "mysql", "mongodb"} for p in PARTES.values())
    def efeitos(t, cab):
        r = pede(t.parte, t.metodo, t.alvo, cab, t.corpo); time.sleep(.3)
        gravou = {forma(s) for q, s in consultas(r.inicio - .001) if escreve.match(s)}
        return gravou | {nome_da_rota(u) for u in le_gravacoes() if u.metodo not in ("GET", "HEAD") and u.codigo < 300 and r.inicio <= u.inicio <= r.fim}
    for rota, t in modelos.items():
        if "[ação" not in rota or t.codigo >= 400 or not (um(t.cab, "cookie") or um(t.cab, "authorization")): continue
        certo = efeitos(t, credencial(rota, limpo(t.cab)))
        if certo and certo <= efeitos(t, limpo(t.cab, sem_login=True)): achou("permissao", rota, "a ação gravou do mesmo jeito para quem não entrou. Confira a sessão dentro da ação, e não só na página.")
        elif not certo and not com_banco: avisa("permissao", rota, "não dá para ver de fora se ela roda sem login. Prove isso num teste.")


def bash(comando, **ambiente):
    r = subprocess.run(["bash", "-euo", "pipefail", *comando.split()], capture_output=True, text=True, timeout=120, env={**os.environ, **ambiente}, stdin=subprocess.DEVNULL)
    if r.returncode: raise RuntimeError(f"{comando}: {curto(r.stderr or r.stdout, 300)}")
    return [l for l in r.stdout.splitlines() if l.strip()]


def permissoes(modelos, regras):
    pessoas, rotas = regras.get("pessoas", []), {}
    if len(pessoas) < 2: achou("permissao", "permissoes.json", "são precisas ao menos duas pessoas, para uma tentar ver o que é da outra."); return {}
    try: chaves = {p: [tuple(l.split(": ", 1)) for l in bash(f"roteiros/_entrar.sh {p}") if ": " in l] for p in pessoas}
    except (RuntimeError, OSError, subprocess.TimeoutExpired) as e: achou("permissao", "roteiros/_entrar.sh", f"não consegui entrar: {e}"); return {}
    for p, c in chaves.items():
        if not c: achou("permissao", "roteiros/_entrar.sh", f"não escreveu o cabeçalho de {p}, como \"Authorization: Bearer ...\"."); return {}
    for rota, r in regras["rotas"].items():
        rotas[rota] = r if isinstance(r, dict) else {"pode": r}
        if rotas[rota].get("pode") != "todos" and not isinstance(rotas[rota].get("pode"), list) or rota.count(" ") < 2:
            achou("permissao", rota, "fora do formato. É \"api GET /pedidos\": [\"ana\"], ou \"todos\". O resto está no começo de scripts/ataques.py."); return {}
    escritas = {sem_nomes(r) for r in rotas}
    for p in PARTES.values():
        for rota in p["rotas"]:  # o começo do caminho pode vir de fora do arquivo: basta uma que acabe igual
            metodo, caminho = sem_nomes(rota).split(" ", 1)
            if not any(e.startswith(f"{p['pasta']} {metodo} ") and e.endswith(caminho) for e in escritas):
                achou("permissao", f"{p['pasta']} {rota}", "existe no código e não está em permissoes.json. Diga quem pode usá-la.")
    usadas = {sem_nomes(r): t for r, t in modelos.items()}
    for rota, r in rotas.items():
        pode = r["pode"]
        if pode == "todos": continue
        if estranhas := (set(pode) | set(r.get("ve", []))) - set(pessoas): achou("permissao", rota, f"{', '.join(estranhas)}: não está em \"pessoas\"."); continue
        parte, metodo, caminho = rota.split(" ", 2)
        if parte not in PARTES: achou("permissao", rota, "comece pela pasta da parte: \"api GET /pedidos\"."); continue
        t = usadas.get(sem_nomes(rota))
        if not t and metodo != "GET" and "corpo" not in r and metodo != "DELETE": achou("permissao", rota, "nenhum roteiro usa esta rota, então não sei o que mandar. Escreva o roteiro, ou ponha \"corpo\"."); continue
        try: confere_rota(rota, parte, metodo, caminho, r, t, chaves)
        except (RuntimeError, OSError, subprocess.TimeoutExpired) as e: achou("permissao", rota, str(e))
        contas["permissões"] += 1
    return {sem_nomes(rota): chaves[r["pode"][0]] for rota, r in rotas.items() if r["pode"] != "todos" and r["pode"] and r["pode"][0] in chaves}


def confere_rota(rota, parte, metodo, caminho, r, t, chaves):
    corpo = json.dumps(r["corpo"]).encode() if "corpo" in r else t.corpo if t and t.corpo else None
    comuns = [("content-type", um(t.cab, "content-type") if t and um(t.cab, "content-type") else "application/json")] if corpo else []
    if t: comuns += [(n, v) for n, v in limpo(t.cab, sem_login=True) if n.startswith("next-") or n == "accept"]
    ve = r.get("ve", r["pode"]) if "cria" in r else []

    def novo():
        marca, com_id = "mx" + secrets.token_hex(6), None
        if "cria" in r: com_id = bash(r["cria"], MARCA=marca)[-1].strip()
        usado, pedacos = (urllib.parse.urlsplit(t.alvo).path if t else caminho).split("/"), []
        for i, s in enumerate(caminho.split("/")):
            if not s.startswith("{"): pedacos.append(s); continue
            nome = s.strip("{}. ")
            if com_id is not None and nome not in r.get("com", {}): pedacos.append(urllib.parse.quote(com_id, safe="")); com_id = None
            elif nome in r.get("com", {}): pedacos.append(urllib.parse.quote(str(r["com"][nome]), safe=""))
            elif i < len(usado) and not usado[i].startswith("{"): pedacos.append(usado[i])
            else: raise RuntimeError(f"não sei o valor de {s}: use \"cria\" ou \"com\".")
        pergunta = urllib.parse.urlsplit(t.alvo).query if t else ""
        return marca.encode(), "/".join(pedacos) + ("?" + pergunta if pergunta else "")

    marca, alvo = novo()
    for pessoa in ["ninguém", *(p for p in chaves if p not in r["pode"])]:
        x = pede(parte, metodo, alvo, [*comuns, *chaves.get(pessoa, [])], corpo)
        quem = "quem não entrou" if pessoa == "ninguém" else pessoa
        if marca in x.conteudo: achou("permissao", rota, f"{quem} viu o que é de {', '.join(ve) or 'outra pessoa'}. Confira o dono antes de responder."); return
        if x.codigo not in (401, 403, 404) and not 300 <= x.codigo < 400:
            achou("permissao", rota, f"{quem} não podia, e recebeu {x.codigo} em vez de 401, 403 ou 404: {curto(x.conteudo, 80)}"); return
    # Se o que não podia passou calado, o objeto mudou: a dona o procura de novo.
    if "cria" in r and metodo in ("PUT", "PATCH", "DELETE"):
        x = pede(parte, "GET", alvo, chaves[ve[0]] if ve else [])
        if x.codigo == 404 and any(c["metodo"] == "GET" and c["padrao"].fullmatch(alvo.split("?")[0]) for c in PARTES[parte]["conhecidas"]) or (x.codigo == 200 and marca not in x.conteudo):
            achou("permissao", rota, "respondeu que não podia, mas mudou ou apagou o que era da outra pessoa."); return
    for i, pessoa in enumerate(r["pode"]):
        if i and metodo == "DELETE" and "cria" in r: marca, alvo = novo()
        x = pede(parte, metodo, alvo, [*comuns, *chaves[pessoa]], corpo)
        if x.codigo in (0, 401, 403, 404) or x.codigo >= 500: achou("permissao", rota, f"{pessoa} devia poder, e recebeu {x.codigo}: {curto(x.conteudo, 80)}"); return
        if "cria" in r and metodo == "GET":
            if pessoa in ve and marca not in x.conteudo: achou("permissao", rota, f"a resposta de {pessoa} não traz o texto de $MARCA, então a prova não prova nada. Ponha $MARCA num campo que a resposta mostra."); return
            if pessoa not in ve and marca in x.conteudo: achou("permissao", rota, f"{pessoa} viu o que é de {', '.join(ve)}. Mostre a cada um só o que é dele."); return


def etapa(nome, funcao, *args):
    """Um defeito deste script não pode parar a entrega nem passar calado: vira aviso, com o que ficou sem conferir."""
    try: return funcao(*args)
    except Exception as e:  # qualquer um
        avisa("script", nome, f"esta conferência quebrou no meio e não provou nada ({type(e).__name__}: {curto(str(e))}, linha {traceback.extract_tb(e.__traceback__)[-1].lineno} de ataques.py). O defeito é do script, e não do projeto.")


def principal():
    modelos, regras, escritas = {}, None, []
    if os.path.exists("permissoes.json"):
        try: regras = json.load(open("permissoes.json", encoding="utf-8")); escritas = [r.split(" ", 1) for r in regras["rotas"]]
        except (ValueError, KeyError, TypeError) as e: print(f"FALHOU: permissoes.json está fora do formato: {e!r}. O formato está no começo de scripts/ataques.py."); return 1
    for nome, p in PARTES.items(): conhece(nome, {*p["rotas"], *(r[1] for r in escritas if len(r) == 2 and r[0] == nome and " " in r[1])})
    trocas = [t for t in le_gravacoes() if t.parte in PARTES]
    for t in trocas:
        rota = nome_da_rota(t)
        if ESTATICO.search(urllib.parse.urlsplit(t.alvo).path): continue
        olha(rota, t)
        if t.metodo in ("OPTIONS", "HEAD"): continue
        nota = lambda x: (x.codigo < 300, x.codigo < 400, "rsc" not in dict(x.cab), len(x.alvo.split("?")) > 1, bool(x.corpo))
        if rota not in modelos or nota(t) > nota(modelos[rota]): modelos[rota] = t
    if not modelos: print("FALHOU: ataques: o gravador não viu nenhum pedido. Os roteiros usam $URL_<PASTA>?"); return 1
    if contas["ilegíveis"]: avisa("ataques", f"{contas['ilegíveis']} conexões", "não consegui ler o que passou nelas (WebSocket ou HTTP/2), então não ataquei.")
    etapa("consultas repetidas", conta_consultas, trocas)
    etapa("índices", chaves_sem_indice)

    tem_login = (any("keycloak" in p["usa"] for p in PARTES.values()) or any(um(t.cab, "authorization") for t in trocas)
                 or any(re.match(r"[^=]*(sess|token|auth|jwt)", v, re.I) for t in trocas for n, v in t.volta if n == "set-cookie"))
    donos = (etapa("permissoes.json", permissoes, modelos, regras) or {}) if regras else {}
    if tem_login and not regras: achou("permissao", "permissoes.json", "o projeto tem login, e falta dizer quem pode usar cada rota. O formato está no começo de scripts/ataques.py.")

    def credencial(rota, cab):  # a chave da pessoa certa, nova: a que o roteiro usou pode ter vencido
        nova = donos.get(sem_nomes(rota))
        # Cada cabeçalho novo entra no lugar do antigo. Dois Origin, por exemplo, seriam recusados, e a rota ficaria sem ataque.
        troca = {"authorization", "cookie", *(n.lower() for n, _ in nova or ())}
        return [*(c for c in cab if c[0] not in troca), *nova] if nova else cab

    if tem_login or regras:
        etapa("ações sem login", acoes_sem_login, modelos, lambda rota, cab: cab)
        etapa("campos a mais", campos_de_mais, modelos, credencial)
    etapa("volume", cresce_com_os_dados, modelos, credencial)
    etapa("entradas estranhas", ataca, modelos, credencial)
    return conta_tudo()


def conta_tudo():
    aceitos, ruim, juntos = {}, 0, {}
    # Só na atualização da esteira, que não muda o código: o que for achado já estava lá, e quem conserta é a próxima entrega.
    so_avisa = os.environ.get("ATAQUES_AVISA")
    if os.path.exists("aceitos.txt"):
        for linha in open("aceitos.txt", encoding="utf-8"):
            o_que, seta, motivo = linha.partition("=>")
            if seta and motivo.strip() and not linha.startswith("#"): aceitos[sem_nomes(o_que.strip())] = motivo.strip()
    for (regra, rota), texto in sorted(avisos.items(), key=lambda a: a[0][1]):
        if sem_nomes(f"{regra} {rota}") not in aceitos: print(f"aviso   [{regra}] {rota}: {texto}")
    for (regra, rota), texto in sorted(achados.items(), key=lambda a: a[0][1]):
        if motivo := aceitos.get(sem_nomes(f"{regra} {rota}")): print(f"aceito  [{regra}] {rota}: {motivo}")
        else: juntos.setdefault((regra, texto), []).append(rota)
    for (regra, texto), rotas in juntos.items():
        print(f"{'::warning::' if so_avisa else 'FALHOU: '}[{regra}] {', '.join(rotas[:3])}{f' e mais {len(rotas) - 3}' if len(rotas) > 3 else ''}: {texto}"); ruim += 1
    print(f"{'FALHOU:' if ruim and not so_avisa else 'ok     '} ataques: {ruim} falhas em {contas['rotas']} rotas, com {contas['pedidos']} pedidos estranhos"
          + (f", {contas['permissões']} permissões conferidas" if contas["permissões"] else "") + (f", {contas['consultas']} consultas ao banco lidas" if contas["consultas"] else "")
          + f" ({time.time() - COMECO:.0f} s)")
    if ruim and not so_avisa: print("Algum não é falha? Quem decide é o dono, com uma linha em aceitos.txt: <regra> <rota> => <motivo>")
    return ruim > 0 and not so_avisa


sys.exit(principal())
