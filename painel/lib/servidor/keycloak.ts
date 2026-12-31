import { createHash } from "node:crypto";

const ESPERA = 5000;

/** Os dois identificadores do painel no Keycloak: o dele, e o do assistente, com que fala em nome da pessoa. */
export type Cliente = "painel" | "assistente";
export type Crachas = { acesso: string; renova: string; venceEm: number };

/** O Keycloak não respondeu, ou respondeu com erro dele. */
export class LoginForaDoAr extends Error {}
/** O Keycloak respondeu que não: código usado, sessão encerrada, pessoa desligada. */
export class LoginRecusado extends Error {}

const emissor = () => process.env.KEYCLOAK_ISSUER ?? "";
/** Por onde o servidor o acha. No Docker, não é o endereço que o navegador usa. */
const porDentro = () => process.env.KEYCLOAK_POR_DENTRO || emissor();
const volta = () => `${process.env.URL_PAINEL}/entrar/volta`;

async function chama(caminho: string, corpo?: Record<string, string>) {
  let resposta: Response;
  try {
    resposta = await fetch(`${porDentro()}${caminho}`, {
      cache: "no-store",
      signal: AbortSignal.timeout(ESPERA),
      ...(corpo && { method: "POST", body: new URLSearchParams(corpo) }),
    });
  } catch (causa) {
    throw new LoginForaDoAr("o Keycloak não respondeu", { cause: causa });
  }
  if (resposta.status >= 500) throw new LoginForaDoAr(`o Keycloak respondeu ${resposta.status}`);
  if (!resposta.ok) throw new LoginRecusado(`o Keycloak respondeu ${resposta.status}`);
  return resposta;
}

async function pedeCrachas(corpo: Record<string, string>): Promise<Crachas> {
  const pedidoEm = Date.now();
  const lido = await (await chama("/protocol/openid-connect/token", corpo)).json();
  return { acesso: lido.access_token, renova: lido.refresh_token, venceEm: pedidoEm + lido.expires_in * 1000 };
}

/** Sem esta conferência, a pessoa cairia numa página de erro do navegador. */
export const confereNoAr = () => chama("/.well-known/openid-configuration");

/** O do assistente aproveita o login que a pessoa acabou de fazer: nunca mostra tela. */
export function enderecoDoLogin(state: string, prova: string, cliente: Cliente = "painel") {
  const pergunta = new URLSearchParams({
    client_id: cliente,
    response_type: "code",
    scope: "openid",
    redirect_uri: volta(),
    state,
    code_challenge: createHash("sha256").update(prova).digest("base64url"),
    code_challenge_method: "S256",
    prompt: cliente === "painel" ? "login" : "none",
  });
  return `${emissor()}/protocol/openid-connect/auth?${pergunta}`;
}

export const troca = (codigo: string, prova: string, cliente: Cliente = "painel") =>
  pedeCrachas({ client_id: cliente, grant_type: "authorization_code", code: codigo, code_verifier: prova, redirect_uri: volta() });

export const renova = (crachas: Crachas, cliente: Cliente) =>
  pedeCrachas({ client_id: cliente, grant_type: "refresh_token", refresh_token: crachas.renova });

export const encerraNoKeycloak = (crachas: Crachas) =>
  chama("/protocol/openid-connect/logout", { client_id: "painel", refresh_token: crachas.renova });

/** De quem é o crachá. Veio direto do Keycloak: a assinatura quem confere é quem o recebe. Vazio se não dá para ler. */
export function donoDe({ acesso }: Crachas): string {
  try {
    const { preferred_username: dono } = JSON.parse(Buffer.from(acesso.split(".")[1], "base64url").toString());
    return typeof dono === "string" ? dono : "";
  } catch {
    return "";
  }
}
