/** O endereço vai relativo: atrás de outro servidor, o painel não sabe o próprio nome. */
export const vaiPara = (endereco: string, cookie?: string) =>
  new Response(null, { status: 303, headers: { Location: endereco, "Cache-Control": "no-store", ...(cookie && { "Set-Cookie": cookie }) } });

/** O navegador sempre diz de que site veio um POST. Sem dizer, ou de outro, não vale. */
export function mesmoSite(pedido: Request) {
  const origem = pedido.headers.get("origin");
  return origem !== null && URL.canParse(origem) && new URL(origem).host === pedido.headers.get("host");
}

export const responde = (dados: object) => Response.json(dados, { headers: { "Cache-Control": "no-store" } });
