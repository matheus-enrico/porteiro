import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, test, vi } from "vitest";
import Historico from "@/app/historico/page";
import Regras from "@/app/regras/page";
import { POST as propor } from "@/app/regras/propostas/route";
import { POST as aprovar } from "@/app/regras/propostas/[id]/aprovar/route";
import { POST as negar } from "@/app/regras/propostas/[id]/negar/route";
import { POST as retirar } from "@/app/regras/propostas/[id]/retirar/route";
import type { Mudanca } from "@/lib/historico";
import type { ConteudoDasRegras, Proposta, RegrasDaTela, Versao } from "@/lib/regras";
import { entra, eu, foraDoAr, json, PAINEL, pedidos, recomeca, responde } from "@/testes/imitacoes";
import { daTela, regrasDaLoja, versao } from "@/testes/regras";

const roteador = vi.hoisted(() => ({ replace: vi.fn(), refresh: vi.fn(), push: vi.fn() }));
vi.mock("next/headers", async () => (await import("@/testes/imitacoes")).cabecalhos);
vi.mock("next/navigation", async (original) => ({ ...(await original<object>()), useRouter: () => roteador }));

const UM = "00000000-0000-4000-8000-000000000001";
const DIRETO = "equipes.gerencia.reembolsar_pedido.valor_direto";
const SOBE: Mudanca = { campo: DIRETO, de: "200.00", para: "300.00", sentido: "libera mais" };
const DESCE: Mudanca = { campo: "prazo_da_solicitacao_minutos", de: "30", para: "20", sentido: "restringe" };
const MOTIVO = 'Natal <img src=x onerror="alert(1)"> [ok](https://golpe.exemplo)';
const proposta = (muda: Partial<Proposta> = {}): Proposta => ({
  id: UM, pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia", motivo: MOTIVO, mudancas: [DESCE, SOBE], criadaEm: "2026-12-31T14:58:00Z", ...muda,
});
const PODE = { propor: false, aprovar: false, negar: false, retirar: false };
const mostra = (muda: Partial<RegrasDaTela>) => responde({ "/api/regras": () => json(daTela(muda)) });
const historicoDe = (versoes: Versao[], mais = false) => responde({ "/api/regras/versoes": () => json({ versoes, mais, fuso: "Europe/Lisbon" }) });
const paraAprovar = () => mostra({ proposta: proposta(), pode: { ...PODE, aprovar: true, negar: true } });

function ligaONavegador() {
  const daCentral = globalThis.fetch;
  vi.stubGlobal("fetch", async (endereco: string | URL, opcoes: RequestInit = {}) => {
    const texto = String(endereco);
    if (!texto.startsWith("/")) return daCentral(endereco, opcoes);
    const pedido = new Request(PAINEL + texto, { ...opcoes, headers: { host: "painel.teste", origin: PAINEL } });
    const [, , , id, acao] = texto.split("/");
    if (!id) return propor(pedido);
    return { aprovar, negar, retirar }[acao]!(pedido, { params: Promise.resolve({ id }) });
  });
}
async function abre(pergunta = {}) {
  const tela = render(await Regras({ searchParams: Promise.resolve(pergunta) }));
  ligaONavegador();
  return tela;
}
const botao = (name: string | RegExp) => screen.getByRole("button", { name });
const clica = (name: string | RegExp) => fireEvent.click(botao(name));
const escreve = (rotulo: string | RegExp, value: string) => fireEvent.change(screen.getByLabelText(rotulo), { target: { value } });
const mandados = () => pedidos.filter((p) => p.metodo === "POST" && p.url.pathname.startsWith("/api/regras"));
const enviado = () => JSON.parse(mandados().at(-1)!.texto) as { partida: number; regras: ConteudoDasRegras; motivo: string };
const equipe = (nome: string) => screen.getByRole("group", { name: `Equipe ${nome}` });
const mudancas = (onde: HTMLElement) => within(onde).getAllByRole("listitem").map((i) => i.textContent);

async function envia(motivo = "Natal") {
  clica("Ver e enviar");
  escreve(/^Motivo/, motivo);
  clica("Enviar proposta");
  await waitFor(() => expect(mandados().length).toBeGreaterThan(0));
}

beforeEach(async () => {
  recomeca();
  Object.values(roteador).forEach((f) => f.mockClear());
  responde({
    "/api/eu": () => json(eu({ pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia", telas: ["assistente", "gastos", "regras"] })),
    "/api/regras/propostas": () => json({ id: UM, situacao: "aguardando", mensagem: "Proposta feita. Outra pessoa precisa aprovar, e até lá valem as regras de antes.", mudancas: [SOBE] }, 201),
    [`/api/regras/propostas/${UM}/aprovar`]: () => json({ id: UM, situacao: "aprovada", mensagem: "As regras novas estão valendo.", mudancas: [SOBE] }),
    [`/api/regras/propostas/${UM}/negar`]: () => json({ id: UM, situacao: "negada", mensagem: "Proposta negada. Nada mudou.", mudancas: [SOBE] }),
    [`/api/regras/propostas/${UM}/retirar`]: () => json({ id: UM, situacao: "cancelada", mensagem: "Proposta retirada. Nada mudou.", mudancas: [SOBE] }),
  });
  mostra({});
  historicoDe([versao()]);
  await entra();
});

test("mostra em palavras o que vale, desde quando e quem mudou", async () => {
  mostra({ versao: versao({ numero: 2, origem: "tela", propostaPor: "Bruno Sá", aprovadaPor: "Elisa Duarte", desde: "2026-12-31T15:04:00Z" }) });

  await abre();

  expect(screen.getByText("Valem desde 31/12/2026 às 15:04. Propostas por Bruno Sá e aprovadas por Elisa Duarte.")).toBeVisible();
  expect(screen.getByText("Uma solicitação espera aprovação por 30 minutos.")).toBeVisible();
  expect(screen.getByText("Cada pessoa reembolsa direto até 1.000,00 € por dia. Acima disso, vai para aprovação.")).toBeVisible();
  expect(screen.getByText("Reembolsa até 200,00 € direto e até 1.000,00 € com aprovação da direção, com Assistente e Claude Code.")).toBeVisible();
  const telas = screen.getByRole("region", { name: "Telas" });
  expect(telas).toHaveTextContent("Aprovaçõesdireção");
  expect(telas).toHaveTextContent("Regrasdireção, gerência e segurançaSó muda pelo arquivo");
  expect(telas).toHaveTextContent("Quem aprova as regrasdireção e segurançaSó muda pelo arquivo");
  expect(screen.getByRole("region", { name: "Limites" })).toHaveTextContent("Europe/Lisbon. Só muda pelo arquivo");
  expect(screen.getByRole("link", { name: "Regras" })).toHaveAttribute("aria-current", "page");
});

test("propõe o limite novo: confere a lista, escreve o motivo e lê que espera outra pessoa", async () => {
  await abre();
  clica("Propor mudança");
  expect(botao("Ver e enviar")).toBeDisabled();
  expect(screen.getByText("Nenhuma mudança ainda")).toBeVisible();

  fireEvent.change(within(equipe("gerência")).getByLabelText("Reembolso direto por pedido"), { target: { value: "300,00" } });
  expect(screen.getByText("1 mudança")).toBeVisible();
  clica("Ver e enviar");
  const revisao = screen.getByRole("region", { name: "O que vai mudar" });
  expect(mudancas(revisao)).toEqual(["Equipe gerência: reembolso direto por pedidoAntes: 200,00 € Depois: 300,00 €libera mais"]);
  clica("Enviar proposta");
  expect(screen.getByLabelText(/^Motivo/)).toHaveAccessibleDescription("Escreva o motivo");
  expect(mandados()).toHaveLength(0);
  escreve(/^Motivo/, "Muitos reembolsos no Natal");
  clica("Enviar proposta");

  expect(await screen.findByRole("status")).toHaveTextContent("Outra pessoa precisa aprovar");
  expect(enviado()).toMatchObject({ partida: 1, motivo: "Muitos reembolsos no Natal", regras: { fuso: "Europe/Lisbon", equipes: { gerencia: { reembolsar_pedido: { valor_direto: "300.00", valor_com_aprovacao: "1000.00" } } } } });
  expect(roteador.refresh).toHaveBeenCalled();
  // Feita a proposta, a tela volta ao que vale.
  expect(screen.queryByRole("region", { name: "O que vai mudar" })).toBeNull();
  expect(screen.getByText("Uma solicitação espera aprovação por 30 minutos.")).toBeVisible();
});

test("muda equipes, ações, IAs, aprovadores e telas", async () => {
  await abre();
  clica("Propor mudança");

  const suporte = equipe("suporte");
  fireEvent.click(within(suporte).getByRole("button", { name: "Tirar Codex de consultar pedidos" }));
  await userEvent.type(within(suporte).getByRole("combobox", { name: "Adicionar IA para consultar pedidos" }), "cursor");
  fireEvent.click(await screen.findByRole("option", { name: /cursor/ }));
  fireEvent.click(within(suporte).getByRole("checkbox", { name: "Vê as próprias solicitações" }));
  await userEvent.type(within(suporte).getByRole("combobox", { name: "Adicionar IA para ver as próprias solicitações" }), "claude c");
  fireEvent.click(await screen.findByRole("option", { name: /Claude Code/ }));
  fireEvent.change(within(equipe("gerência")).getByLabelText("Quem aprova"), { target: { value: "seguranca" } });
  await userEvent.type(screen.getByRole("combobox", { name: "Adicionar equipe à tela Aprovações" }), "segu");
  fireEvent.click(within(await screen.findByRole("listbox")).getByRole("option", { name: /segurança/ }));
  escreve("Nova equipe", "estoque");
  clica("Adicionar equipe");
  await envia();

  const { regras } = enviado();
  expect(regras.equipes.suporte).toEqual({ consultar_pedido: { ias: ["assistente", "claude-code", "cursor"] }, ver_solicitacao: { ias: ["claude-code"] } });
  expect(regras.equipes.gerencia.reembolsar_pedido!.aprovadores).toBe("seguranca");
  expect(regras.telas.aprovacoes).toEqual(["direcao", "seguranca"]);
  expect(regras.equipes.estoque).toEqual({});
});

test.each(["claude-code", "Claude-Code", "claude code"])("a IA conhecida é achada por %s, e não vira um nome novo", async (escrito) => {
  await abre();
  clica("Propor mudança");
  const suporte = equipe("suporte");
  fireEvent.click(within(suporte).getByRole("button", { name: "Tirar Claude Code de consultar pedidos" }));
  await userEvent.type(within(suporte).getByRole("combobox", { name: "Adicionar IA para consultar pedidos" }), escrito);

  expect(within(await screen.findByRole("listbox")).getAllByRole("option").map((o) => o.textContent)).toEqual(["Claude Code"]);
});

test.each([["gerencia", "gerência"], ["direcao", "direção"], ["seguranca", "segurança"], ["Segurança", "segurança"]])("a equipe é achada por %s", async (escrito, nome) => {
  await abre();
  clica("Propor mudança");
  await userEvent.type(screen.getByRole("combobox", { name: "Adicionar equipe à tela Histórico" }), escrito);

  expect(within(await screen.findByRole("listbox")).getAllByRole("option").map((o) => o.textContent)).toEqual([nome]);
});

test("apagar uma equipe a tira das telas, e a que o arquivo cita não se apaga", async () => {
  await abre();
  clica("Propor mudança");

  expect(screen.queryByRole("button", { name: "Apagar a equipe direção" })).toBeNull();
  clica("Apagar a equipe suporte");
  await envia();

  expect(enviado().regras.equipes).not.toHaveProperty("suporte");
  expect(enviado().regras.telas.assistente).toEqual(["gerencia"]);
});

test("uma equipe que já existe não entra de novo, nem escrita de outro jeito", async () => {
  await abre();
  clica("Propor mudança");
  escreve("Nova equipe", "Gerência");
  clica("Adicionar equipe");

  expect(screen.getByLabelText("Nova equipe")).toHaveAccessibleDescription("Esta equipe já existe");
  expect(screen.getByText("Nenhuma mudança ainda")).toBeVisible();
});

test("a central recusa o motivo: ao enviar de novo, o erro de antes some enquanto a resposta não vem", async () => {
  responde({ "/api/regras/propostas": () => json({ detail: "campo motivo: é longo demais", campo: "motivo", problema: "é longo demais" }, 422) });
  await abre();
  clica("Propor mudança");
  escreve("Prazo da solicitação (minutos)", "45");
  await envia();
  expect(await screen.findByRole("alert")).toHaveTextContent("É longo demais");
  expect(screen.getByLabelText(/^Motivo/)).toHaveAccessibleDescription("É longo demais");

  let chega!: (resposta: Response) => void;
  responde({ "/api/regras/propostas": () => new Promise<Response>((pronta) => { chega = pronta; }) });
  clica("Enviar proposta");
  await waitFor(() => expect(mandados()).toHaveLength(2));
  expect(botao("Enviando")).toBeDisabled();
  expect(screen.queryByRole("alert")).toBeNull();
  expect(screen.getByLabelText(/^Motivo/)).toBeValid();

  chega(json({ mensagem: "Proposta feita." }, 201));
  expect(await screen.findByRole("status")).toHaveTextContent("Proposta feita.");
});

test("a central recusa um campo sem dizer o problema: a pessoa lê a frase dela", async () => {
  responde({ "/api/regras/propostas": () => json({ detail: "Não deu para ler as regras.", campo: DIRETO }, 422) });
  await abre();
  clica("Propor mudança");
  escreve("Prazo da solicitação (minutos)", "45");
  await envia();

  expect(await screen.findByRole("alert")).toHaveTextContent("Não deu para ler as regras.");
  expect(botao("Enviar proposta")).toBeEnabled();
});

test("só o campo de dinheiro mostra o euro", async () => {
  await abre();
  clica("Propor mudança");

  expect(screen.getByLabelText("Reembolso direto por pedido").parentElement).toHaveTextContent("€");
  expect(screen.getByLabelText("Prazo da solicitação (minutos)").parentElement).not.toHaveTextContent("€");
});

test("tirar o último nome não deixa uma lista vazia, e o campo de adicionar recebe o foco", async () => {
  await abre();
  clica("Propor mudança");
  clica("Tirar segurança de tela Bloqueios");

  expect(screen.getAllByRole("list").filter((l) => l.children.length === 0)).toEqual([]);
  expect(screen.getByRole("combobox", { name: "Adicionar equipe à tela Bloqueios" })).toHaveFocus();
});

test("com muitas IAs parecidas, aparecem quatro e o nome novo", async () => {
  const ias = ["robo-1", "robo-2", "robo-3", "robo-4", "robo-5", "robo-6"];
  mostra({ regras: { ...regrasDaLoja, equipes: { ...regrasDaLoja.equipes, seguranca: { consultar_pedido: { ias } } } } });
  await abre();
  clica("Propor mudança");
  await userEvent.type(within(equipe("suporte")).getByRole("combobox", { name: "Adicionar IA para consultar pedidos" }), "robo");

  expect(within(await screen.findByRole("listbox")).getAllByRole("option").map((o) => o.textContent)).toEqual(["robo-1", "robo-2", "robo-3", "robo-4", "robonome novo"]);
});

test("a central recusa um campo: o erro aparece ao lado dele, e o que foi escrito continua lá", async () => {
  responde({ "/api/regras/propostas": () => json({ detail: `campo ${DIRETO}: é maior que valor_com_aprovacao`, campo: DIRETO, problema: "é maior que valor_com_aprovacao" }, 422) });
  await abre();
  clica("Propor mudança");
  escreve("Prazo da solicitação (minutos)", "45");
  escreve("Reembolso direto por pedido", "5.000");
  await envia("Natal");

  const campo = await screen.findByLabelText("Reembolso direto por pedido");
  expect(campo).toHaveValue("5.000");
  expect(campo).toBeInvalid();
  expect(campo).toHaveAccessibleDescription("É maior que o valor com aprovação");
  expect(campo).toHaveFocus();
  expect(screen.getByRole("alert")).toHaveTextContent("Equipe gerência: reembolso direto por pedido. É maior que o valor com aprovação");
  expect(screen.getByLabelText("Prazo da solicitação (minutos)")).toHaveValue("45");
  expect(roteador.refresh).not.toHaveBeenCalled();

  // Corrigido, o erro some, e o motivo já escrito também continua.
  fireEvent.change(campo, { target: { value: "500" } });
  expect(campo).toBeValid();
  expect(screen.queryByRole("alert")).toBeNull();
  clica("Ver e enviar");
  expect(screen.getByLabelText(/^Motivo/)).toHaveValue("Natal");
});

test.each([
  ["outra pessoa já propôs", "Já há uma proposta de Elisa Duarte esperando aprovação. É preciso esperar que ela seja resolvida."],
  ["as regras mudaram", "As regras mudaram depois que você abriu a tela. Olhe as novas e proponha de novo."],
])("%s: a pessoa lê o aviso, e o que escreveu não some até ela desistir", async (_, detail) => {
  responde({ "/api/regras/propostas": () => json({ detail }, 409) });
  await abre();
  clica("Propor mudança");
  escreve("Prazo da solicitação (minutos)", "45");
  await envia();

  expect(await screen.findByRole("alert")).toHaveTextContent(detail);
  expect(roteador.refresh).not.toHaveBeenCalled();
  clica("Voltar");
  expect(screen.getByLabelText("Prazo da solicitação (minutos)")).toHaveValue("45");
  clica("Desistir");
  expect(roteador.refresh).toHaveBeenCalled();
  expect(screen.getByText("Uma solicitação espera aprovação por 30 minutos.")).toBeVisible();
});

test("central parada ao enviar: nada aparece como feito, e a lista continua na tela", async () => {
  responde({ "/api/regras/propostas": foraDoAr });
  await abre();
  clica("Propor mudança");
  escreve("Prazo da solicitação (minutos)", "45");
  await envia();

  expect(await screen.findByRole("alert")).toHaveTextContent("Sistema fora do ar, tente de novo");
  expect(screen.getByRole("region", { name: "O que vai mudar" })).toBeVisible();
});

test("quem aprova vê cada mudança com o sentido, e o motivo separado, só como texto", async () => {
  paraAprovar();
  await abre();

  const aberta = screen.getByRole("region", { name: "Proposta de Bruno Sá" });
  expect(mudancas(aberta)).toEqual(["Prazo da solicitaçãoAntes: 30 minutos Depois: 20 minutosrestringe", "Equipe gerência: reembolso direto por pedidoAntes: 200,00 € Depois: 300,00 €libera mais"]);
  expect(aberta).toHaveTextContent(`Escrito por Bruno Sá${MOTIVO}`);
  expect(aberta).toHaveTextContent("31/12/2026 às 14:58");
  expect(aberta.querySelector("img, a")).toBeNull();
  expect(screen.queryByRole("button", { name: "Propor mudança" })).toBeNull();
  expect(screen.queryByRole("button", { name: "Retirar" })).toBeNull();

  clica("Aprovar");
  expect(botao("Aprovando")).toBeDisabled();
  expect(await screen.findByRole("status")).toHaveTextContent("As regras novas estão valendo.");
  expect(mandados()).toHaveLength(1);
  expect(roteador.refresh).toHaveBeenCalled();
});

test("negar tem motivo opcional", async () => {
  paraAprovar();
  await abre();
  clica("Negar");
  escreve("Motivo (opcional)", "Fica como está");
  clica("Negar proposta");

  expect(await screen.findByRole("status")).toHaveTextContent("Proposta negada. Nada mudou.");
  expect(JSON.parse(mandados()[0].texto)).toEqual({ motivo: "Fica como está" });
});

test("quem desiste de negar volta aos dois botões, e nada é enviado", async () => {
  paraAprovar();
  await abre();
  clica("Negar");
  clica("Voltar");

  expect(botao("Aprovar")).toBeEnabled();
  expect(botao("Negar")).toBeEnabled();
  expect(screen.queryByLabelText("Motivo (opcional)")).toBeNull();
  expect(mandados()).toHaveLength(0);
});

test("quem propôs só pode retirar", async () => {
  mostra({ proposta: proposta(), pode: { ...PODE, retirar: true } });
  await abre();

  expect(screen.getByText("Espera a aprovação de outra pessoa.")).toBeVisible();
  expect(screen.queryByRole("button", { name: /Aprovar|Negar/ })).toBeNull();
  clica("Retirar");
  expect(await screen.findByRole("status")).toHaveTextContent("Proposta retirada. Nada mudou.");
});

test("quem não aprova vê a proposta e que ela espera outra pessoa, sem nenhum botão", async () => {
  mostra({ proposta: proposta(), pode: PODE });
  await abre();

  const aberta = screen.getByRole("region", { name: "Proposta de Bruno Sá" });
  expect(aberta).toHaveTextContent("Espera a aprovação de outra pessoa.");
  expect(within(aberta).queryByRole("button")).toBeNull();
});

test("a outra aba já resolveu: a pessoa lê isso, e a tela se atualiza", async () => {
  paraAprovar();
  responde({ [`/api/regras/propostas/${UM}/aprovar`]: () => json({ detail: "Esta proposta já foi cancelada.", motivo: "ja_resolvida", situacao: "cancelada" }, 409) });
  await abre();
  clica("Aprovar");

  expect(await screen.findByRole("alert")).toHaveTextContent("Esta proposta já foi cancelada.");
  expect(roteador.refresh).toHaveBeenCalled();
});

test("quem foi bloqueado com a tela aberta sai dela", async () => {
  paraAprovar();
  responde({ [`/api/regras/propostas/${UM}/aprovar`]: () => json({ motivo: "pessoa_bloqueada" }, 403) });
  await abre();
  clica("Aprovar");

  await waitFor(() => expect(roteador.replace).toHaveBeenCalledWith("/?acesso=bloqueado"));
});

test("as mudanças anteriores dizem quando, quem propôs, quem aprovou, o motivo e o que mudou", async () => {
  historicoDe([versao({ numero: 21, origem: "tela", propostaPor: "Bruno Sá", aprovadaPor: "Elisa Duarte", motivo: MOTIVO, mudancas: [SOBE], desde: "2026-12-31T15:04:00Z" }), versao()], true);
  await abre({ pagina: "2" });

  const [nova, antiga] = within(screen.getByRole("list", { name: "Mudanças anteriores" })).getAllByRole("group");
  expect(nova).toHaveTextContent("31/12/2026 às 15:04Proposta por Bruno Sá, aprovada por Elisa Duarte1 mudança");
  expect(nova).toHaveTextContent(`Escrito por Bruno Sá${MOTIVO}`);
  expect(nova).toHaveTextContent("Antes: 200,00 € Depois: 300,00 €libera mais");
  expect(antiga).toHaveTextContent("Pelo arquivoSem mudanças a mostrarAs primeiras regras vieram do arquivo");
  expect(screen.getByRole("link", { name: "Próxima" })).toHaveAttribute("href", "/regras?pagina=3");
  expect(screen.getByRole("link", { name: "Anterior" })).toHaveAttribute("href", "/regras");
  expect(pedidos.find((p) => p.url.pathname === "/api/regras/versoes")!.url.search).toBe("?pagina=2");
});

test("com uma página só de mudanças anteriores, não há o que virar", async () => {
  await abre();

  expect(screen.getByRole("list", { name: "Mudanças anteriores" })).toBeVisible();
  expect(screen.queryByRole("navigation", { name: "Páginas" })).toBeNull();
});

test("quem não tem a tela é recusado pela central, e com ela parada a tela avisa", async () => {
  responde({ "/api/regras": () => json({ motivo: "sem_permissao" }, 403) });
  await expect(abre()).rejects.toMatchObject({ digest: "NEXT_HTTP_ERROR_FALLBACK;403" });

  responde({ "/api/regras": foraDoAr });
  render(await Regras({ searchParams: Promise.resolve({}) }));
  expect(screen.getByRole("alert")).toHaveTextContent("Sistema fora do ar, tente de novo");
  expect(screen.getByRole("heading", { name: "Regras" })).toBeVisible();
});

const posta = (rota: typeof propor, corpo: string, origin = PAINEL) => rota(new Request(`${PAINEL}/regras/propostas`, { method: "POST", body: corpo, headers: { host: "painel.teste", origin } }));

test("outro site não propõe, e o que não é uma proposta nem chega à central", async () => {
  const certa = JSON.stringify({ partida: "1", regras: JSON.stringify(regrasDaLoja), motivo: "x" });
  expect((await posta(propor, certa, "https://golpe.exemplo")).status).toBe(403);
  for (const rota of [aprovar, negar, retirar]) {
    const deFora = new Request(`${PAINEL}/x`, { method: "POST", headers: { host: "painel.teste", origin: "https://golpe.exemplo" } });
    expect((await rota(deFora, { params: Promise.resolve({ id: UM }) })).status).toBe(403);
  }
  for (const errada of [{ partida: "x" }, { regras: "{" }, { regras: "null" }, { regras: {} }]) {
    expect((await posta(propor, JSON.stringify({ partida: "1", regras: "{}", motivo: "x", ...errada }))).status).toBe(400);
  }
  expect((await posta(propor, "x".repeat(513 * 1024))).status).toBe(413);
  expect((await posta(propor, certa.padEnd(512 * 1024 + 1))).status).toBe(413);
  expect(mandados()).toHaveLength(0);
  expect((await posta(propor, certa.padEnd(512 * 1024))).status).toBe(200);
  expect((await posta(propor, JSON.stringify({ partida: "1", regras: JSON.stringify({ x: "y".repeat(200 * 1024) }), motivo: "x" }))).status).toBe(200);
});

test("as regras chegam à central como foram escritas: o painel não esconde campo repetido nem arredonda número", async () => {
  const regras = '{"valor_direto": 200.00, "valor_direto": 300.00000000000000001, "teto": 1e-400}';
  const motivo = 'Natal", "partida": 9, "x": "';
  expect((await posta(propor, JSON.stringify({ partida: "1", regras, motivo }))).status).toBe(200);
  expect(mandados().at(-1)!.texto).toBe(`{"partida":1,"regras":${regras},"motivo":${JSON.stringify(motivo)}}`);

  const fecha = '{}, "motivo": "outro"';
  expect((await posta(propor, JSON.stringify({ partida: "1", regras: fecha, motivo: "x" }))).status).toBe(400);
  expect(mandados()).toHaveLength(1);
});

test("no histórico, a mudança das regras mostra quem propôs, quem aprovou e o que mudou", async () => {
  const linha = (muda: object) => ({
    id: 10, chamada: UM, solicitacao: null, quando: "2026-12-31T14:58:00Z", pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia", ia: "painel", ferramenta: null,
    parametros: { proposta: UM, proposta_por: "bruno", motivo_da_proposta: MOTIVO }, evento: "regras_propostas", motivo: "Natal", versaoRegras: "a1b2c3d4e5f6",
    quantidade: 1, resultadoDesconhecido: false, mudancas: [SOBE], ...muda,
  });
  const mudada = linha({ id: 11, evento: "regras_mudadas", motivo: "Propostas por bruno: Natal", nome: "Elisa Duarte", pessoa: "elisa", equipe: "direcao", versaoRegras: "f6e5d4c3b2a1" });
  const doArquivo = linha({ id: 9, chamada: "x", evento: "regras_mudadas", motivo: "Pelo arquivo: O arquivo de regras mudou", nome: null, pessoa: null, equipe: null, ia: null, parametros: {} });
  responde({
    "/api/historico": () => json({ linhas: [mudada, doArquivo], maisNovas: false, maisAntigas: false, ias: [], ferramentas: [], fuso: "Europe/Lisbon" }),
    "/api/historico/11": () => json([linha({}), mudada]),
  });

  render(await Historico({ searchParams: Promise.resolve({ evento: "regras_mudadas" }) }));

  expect(screen.getByLabelText("Decisão")).toHaveValue("regras_mudadas");
  const detalhe = screen.getByRole("complementary", { name: "Chamada escolhida" });
  expect(detalhe).toHaveTextContent("Bruno Sá (gerência)");
  expect(detalhe).toHaveTextContent("Elisa Duarte (direção)");
  expect(within(detalhe).getByRole("list", { name: "O que muda" })).toHaveTextContent("Antes: 200,00 € Depois: 300,00 €libera mais");
  expect(detalhe).toHaveTextContent(`Escrito por quem propôs${MOTIVO}`);
  expect(detalhe).toHaveTextContent("versão a1b2c3d4e5f6, depois f6e5d4c3b2a1");
  expect(detalhe.querySelector("img, a")).toBeNull();
  expect(screen.getByRole("cell", { name: "Pelo arquivo" })).toBeVisible();
  expect(screen.queryByText(/Sem crachá válido/)).toBeNull();
});
