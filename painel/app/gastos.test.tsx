import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, test, vi } from "vitest";
import Gastos from "@/app/gastos/page";
import { GET as pessoas } from "@/app/gastos/pessoas/route";
import type { Gasto } from "@/lib/gastos";
import { entra, eu, json, PAINEL, pedidos, recomeca, responde } from "@/testes/imitacoes";

const vai = vi.hoisted(() => vi.fn());
vi.mock("next/headers", async () => (await import("@/testes/imitacoes")).cabecalhos);
vi.mock("next/navigation", async (original) => ({ ...(await original<object>()), useRouter: () => ({ push: vai }) }));

const gasto = (muda: Partial<Gasto> = {}): Gasto => ({
  dia: "2026-12-31", pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia", chamadas: 12, tokens: 41250, estimado: false, ...muda,
});
const pagina = (linhas: Gasto[], muda: object = {}) => () =>
  json({ linhas, mais: false, teto: 100000, hoje: { tokens: 53650, pessoas: 2 }, fuso: "Europe/Lisbon", ...muda });
const abre = async (pergunta = {}) => render(await Gastos({ searchParams: Promise.resolve(pergunta) }));
const perguntou = () => pedidos.filter((p) => p.url.pathname === "/api/gastos").at(-1)!.url.searchParams.toString();
const celulas = (n: number) => within(screen.getAllByRole("row")[n]).getAllByRole("cell").map((c) => c.textContent);

beforeEach(async () => {
  recomeca();
  vai.mockClear();
  responde({ "/api/eu": () => json(eu({ telas: ["gastos", "historico"] })), "/api/gastos": pagina([gasto()]) });
  await entra();
});

test("abre nos últimos 7 dias, com o gasto de hoje, quantas pessoas e o teto em destaque", async () => {
  await abre();

  expect(perguntou()).toBe("dias=7&pagina=1");
  const hoje = screen.getByRole("region", { name: "Hoje" });
  expect(hoje).toHaveTextContent("53.650");
  expect(hoje).toHaveTextContent("tokens hoje, de 2 pessoas");
  expect(hoje).toHaveTextContent("100.000");
});

test("cada linha diz dia, pessoa, chamadas, tokens e quanto do teto", async () => {
  responde({ "/api/gastos": pagina([gasto(), gasto({ dia: "2026-12-30", nome: "Ana Prado", equipe: "suporte", tokens: 80000, estimado: true })]) });
  await abre();

  expect(celulas(1)).toEqual(["31/12/2026", "Bruno Sá gerência", "12 chamadas", "41.250 tokens", "41%"]);
  expect(celulas(2)).toEqual(["30/12/2026", "Ana Prado suporte", "12 chamadas", "80.000 tokens Estimado", "80%"]);
  const linhas = [...document.querySelectorAll(".uso")].map((u) => u.classList.contains("perto"));
  expect(linhas).toEqual([false, true]);
});

test.each([
  [0, 100000, "0%"], [10, 100000, "menos de 1%"], [99999, 100000, "99%"], [100200, 100000, "100%"], [0, 0, "0%"], [5, 0, "100%"],
])("%i de %i é %s do teto", async (tokens, teto, escrito) => {
  responde({ "/api/gastos": pagina([gasto({ tokens })], { teto }) });
  await abre();

  expect(celulas(1).at(-1)).toBe(escrito);
});

test("período e pessoa vão para o endereço, e o servidor busca de novo", async () => {
  await abre({ pessoa: "bruno", dias: "30", pagina: "2" });
  expect(perguntou()).toBe("dias=30&pessoa=bruno&pagina=2");
  expect(screen.getByRole("combobox", { name: "Pessoa" })).toHaveValue("Bruno Sá");

  await userEvent.selectOptions(screen.getByLabelText("Período"), "Hoje");
  expect(vai).toHaveBeenLastCalledWith("/gastos?dias=1&pessoa=bruno");
});

test("a pessoa é escrita, com sugestões da rota dos gastos", async () => {
  await abre();
  vi.stubGlobal("fetch", async (endereco: string) => {
    expect(endereco).toBe("/gastos/pessoas?comeca=an");
    return json([{ pessoa: "ana", nome: "Ana Prado", equipe: "suporte" }]);
  });

  await userEvent.type(screen.getByRole("combobox", { name: "Pessoa" }), "an");
  await screen.findByRole("option", { name: /Ana Prado/ });
  await userEvent.keyboard("{Enter}");

  expect(vai).toHaveBeenLastCalledWith("/gastos?pessoa=ana");
});

test.each([{ dias: "9999", pagina: "0" }, { dias: "x", pagina: "-1", pessoa: "\0" }, { dias: ["1", "2"], pagina: "99999999" }])("endereço escrito à mão (%j) não derruba a tela", async (pergunta) => {
  await abre(pergunta);

  expect(perguntou()).toBe("dias=7&pagina=1");
});

test("sem ninguém no período, diz isso", async () => {
  responde({ "/api/gastos": pagina([], { hoje: { tokens: 0, pessoas: 0 } }) });
  await abre({ dias: "1" });

  expect(screen.getByText("Ninguém usou o assistente neste período")).toBeVisible();
  expect(screen.queryByRole("table")).toBeNull();
  expect(screen.getByRole("region", { name: "Hoje" })).toHaveTextContent("ninguém usou o assistente");
});

test("as páginas guardam os filtros", async () => {
  responde({ "/api/gastos": pagina([gasto()], { mais: true }) });
  await abre({ dias: "365", pagina: "2" });

  expect(screen.getByRole("link", { name: "Anterior" })).toHaveAttribute("href", "/gastos?dias=365");
  expect(screen.getByRole("link", { name: "Próxima" })).toHaveAttribute("href", "/gastos?dias=365&pagina=3");
});

test("quem não tem a tela é recusado pela central", async () => {
  responde({ "/api/gastos": () => json({ motivo: "sem_permissao" }, 403) });

  await expect(abre()).rejects.toMatchObject({ digest: "NEXT_HTTP_ERROR_FALLBACK;403" });
});

test("central parada: o título fica, com o aviso", async () => {
  responde({ "/api/gastos": () => json({}, 503) });
  await abre({ dias: "30" });

  expect(screen.getByRole("heading", { name: "Gastos" })).toBeVisible();
  expect(screen.getByRole("alert")).toHaveTextContent("Sistema fora do ar, tente de novo");
  expect(screen.getByRole("link", { name: "Tentar de novo" })).toHaveAttribute("href", "/gastos?dias=30");
});

test("as sugestões trazem só o que a tela usa, e a central confere quem pede", async () => {
  const pede = () => pessoas(new Request(`${PAINEL}/gastos/pessoas?comeca=br`));
  responde({ "/api/gastos/pessoas": () => json([{ pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia", senha: "x" }]) });
  expect(await (await pede()).json()).toEqual([{ pessoa: "bruno", nome: "Bruno Sá", equipe: "gerencia" }]);
  responde({ "/api/gastos/pessoas": () => json({}, 403) });
  expect((await pede()).status).toBe(403);
});
