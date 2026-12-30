package br.to.seduc.sgediariowidget

import br.to.seduc.sgediariowidget.worker.SgeSyncWorker
import org.json.JSONObject
import org.jsoup.Connection
import org.jsoup.Jsoup

/**
 * "Sair do SGE" também no servidor. O app não adivinha o endereço de saída: usa o "Sair" que a própria página
 * do SGE oferece, se ela estiver aberta. Sem ele, a saída vale só neste aparelho, como sempre foi.
 */
object SgeEncerrarSessao {
    data class Pedido(val url: String, val post: Boolean, val campos: Map<String, String>)
    private const val ESPERA_MS = 8_000

    /** Só lê a página: procura o formulário ou o link de saída do próprio SGE e devolve o que ele enviaria. */
    const val SCRIPT = """(function(){
var caminho=/\/(sair|logoff|logout|signout|deslogar|desconectar|encerrarsessao)(\/|$)/i;
var nome=/^(sair|sair do sge|sair do sistema|encerrar sess[ãa]o|logout|logoff)$/i;
function aqui(u){try{var x=new URL(u,location.href);return u&&x.origin===location.origin&&x.pathname!=='/'?x:null;}catch(e){return null;}}
function link(u){return {url:u.href,post:false,campos:{}};}
var i,u,fs=document.forms;
for(i=0;i<fs.length;i++){
  u=aqui(fs[i].getAttribute('action'));
  if(!u||!caminho.test(u.pathname))continue;
  var campos={};
  [].forEach.call(fs[i].elements,function(e){if(e.name&&e.type==='hidden')campos[e.name]=e.value;});
  return {url:u.href,post:(fs[i].getAttribute('method')||'').toLowerCase()==='post',campos:campos};
}
var as=document.querySelectorAll('a,button'),reserva=null;
for(i=0;i<as.length;i++){
  var h=as[i].getAttribute('href')||'';
  if(!h||h.charAt(0)==='#'||/^javascript:/i.test(h)){
    var m=(h+' '+(as[i].getAttribute('onclick')||'')).match(/['"](\/[^'"]+)['"]/);
    h=m?m[1]:'';
  }
  u=aqui(h);
  if(!u)continue;
  if(caminho.test(u.pathname))return link(u);
  if(!reserva&&nome.test((as[i].textContent||as[i].title||'').replace(/\s+/g,' ').trim()))reserva=u;
}
return reserva?link(reserva):null;
})()"""

    /** [bruto] é o que o WebView devolve para [SCRIPT]. Endereço de fora do SGE é descartado: o pedido leva a sessão. */
    fun ler(bruto: String?): Pedido? = runCatching {
        val j = JSONObject(bruto.orEmpty())
        val campos = j.getJSONObject("campos")
        Pedido(j.getString("url"), j.getBoolean("post"), campos.keys().asSequence().associateWith(campos::getString))
    }.getOrNull()?.takeIf { SgeNavegacao.ehSge(it.url) && !SgeWebComputador.ehLogin(it.url) }

    /**
     * Pede a saída e confere: com os mesmos cookies, o SGE tem de mandar de volta para a tela de login.
     * Devolve false se o servidor não respondeu ou se continuou aceitando a sessão.
     */
    fun encerrar(pedido: Pedido, cookies: String, agente: String, base: String = SgeSyncWorker.BASE): Boolean = runCatching {
        fun conexao(url: String) = Jsoup.connect(url).header("Cookie", cookies).userAgent(agente).timeout(ESPERA_MS)
            .followRedirects(false).ignoreHttpErrors(true).ignoreContentType(true)
        conexao(pedido.url).data(pedido.campos).method(if (pedido.post) Connection.Method.POST else Connection.Method.GET).execute()
        val inicio = conexao("$base/").method(Connection.Method.GET).execute()
        inicio.statusCode() in 300..399 && SgeWebComputador.ehLogin(inicio.header("Location"))
    }.getOrDefault(false)
}
