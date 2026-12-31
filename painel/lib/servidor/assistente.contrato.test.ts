// @vitest-environment node
import { execFileSync } from "node:child_process";
import { expect, test, vi } from "vitest";
import type { Acao, Mensagem } from "@/lib/assistente";
import { lerConversa, limpaConversa, mandaMensagem } from "./assistente";
import { abre, usa } from "./sessoes";

const navegador = vi.hoisted(() => ({ cookie: "" }));
vi.mock("next/headers", () => ({ cookies: async () => ({ get: () => ({ value: navegador.cookie }) }) }));

const cracha = (cliente: string) => ({
  acesso: execFileSync("../roteiros/_cracha.sh", ["rui", cliente], { encoding: "utf8" }).trim(), renova: "", venceEm: Date.now() + 300_000,
});

test("a conversa traz cada campo que a tela mostra, e limpar apaga", async () => {
  navegador.cookie = abre(cracha("painel"));
  usa(navegador.cookie)!.assistente = { crachas: cracha("assistente") };
  expect((await limpaConversa()).tipo).toBe("ok");
  expect(await lerConversa()).toEqual({ tipo: "ok", dados: { mensagens: [], demonstracao: null } });

  const nova = { id: crypto.randomUUID(), texto: "consulte o pedido 120" };
  const lido = await mandaMensagem(nova);
  if (lido.tipo !== "ok") throw new Error(`o assistente respondeu ${lido.tipo}`);

  expect(lido.dados).toEqual({ mensagem: expect.anything(), demonstracao: true });
  expect(lido.dados.mensagem).toEqual({
    ...nova, resposta: expect.stringContaining("480,00"), feito: [expect.anything()], aviso: null, respondendo: false,
  } satisfies Record<keyof Mensagem, unknown>);
  expect(lido.dados.mensagem.feito[0]).toEqual({
    ferramenta: "consultar_pedido", pedido: "120", valor: null, resultado: "concluído", mensagem: expect.any(String), solicitacao: null,
    dados: { numero: 120, situacao: "entregue", data: "2026-12-02", valor: "480.00" },
  } satisfies Record<keyof Acao, unknown>);
  expect(await lerConversa()).toEqual({ tipo: "ok", dados: { mensagens: [lido.dados.mensagem], demonstracao: true } });

  expect(await mandaMensagem({ ...nova, texto: "outro texto" })).toMatchObject({ tipo: "recusado", codigo: 409, detalhe: expect.stringContaining("outro texto") });
  expect(await mandaMensagem({ id: "x", texto: "olá" })).toMatchObject({ tipo: "recusado", codigo: 400, detalhe: expect.any(String) });
  expect((await limpaConversa()).tipo).toBe("ok");
  expect(await lerConversa()).toMatchObject({ dados: { mensagens: [] } });
}, 30_000);
