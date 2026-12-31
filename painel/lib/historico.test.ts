import { expect, test } from "vitest";
import { decisao, dinheiro, endereco, filtrosDe, hora, nomeDaEquipe, nomeDaIa, perguntaDe } from "./historico";

test.each([
  ["50.00", "50,00 €"],
  ["1500.00", "1.500,00 €"],
  ["1234567.8", "1.234.567,80 €"],
  ["200", "200,00 €"],
  ["12345678901234567890.01", "12.345.678.901.234.567.890,01 €"],
  ["muito", "muito"],
  ["-5.00", "-5.00"],
])("o valor %s aparece como %s", (valor, esperado) => {
  expect(dinheiro(valor)).toBe(esperado);
});

test("a hora é a do fuso das regras", () => {
  expect(hora("2026-12-29T23:05:09Z", "Europe/Lisbon")).toEqual({ dia: "29/12", ano: "2026", minuto: "23:05", segundo: "23:05:09" });
  expect(hora("2026-07-01T23:05:09Z", "Europe/Lisbon")).toMatchObject({ dia: "02/07", minuto: "00:05" });
});

test("sem nada no endereço, abre nos últimos 7 dias, na página 1", () => {
  expect(filtrosDe({})).toEqual({ dias: 7, pessoa: "", ia: "", evento: "", ferramenta: "", pagina: 1 });
});

test("o que não existe no endereço é ignorado", () => {
  const filtros = filtrosDe({ dias: "9999999", evento: "explodiu", pagina: "-3", antes: "1 or 1=1", linha: ["1", "2"], pessoa: "x".repeat(101), ia: "a\0b" });

  expect(filtros).toEqual({ dias: 7, pessoa: "", ia: "", evento: "", ferramenta: "", pagina: 1 });
});

test.each(["toString", "constructor", "__proto__"])("%s, que todo objeto tem, não passa por nome conhecido", (nome) => {
  expect(filtrosDe({ evento: nome }).evento).toBe("");
  expect(decisao(nome)).toEqual({ nome, cor: "" });
  expect(nomeDaEquipe(nome)).toBe(nome);
  expect(nomeDaIa(nome)).toBe(nome);
});

test("cada IA aparece pelo nome, e não pelo identificador", () => {
  expect(["claude-code", "codex", "assistente"].map(nomeDaIa)).toEqual(["Claude Code", "Codex", "Assistente"]);
});

test("mudar um filtro volta à primeira página, e guarda os outros", () => {
  const filtros = filtrosDe({ dias: "30", pessoa: "bruno", antes: "77", pagina: "2", linha: "80" });

  expect(endereco(filtros, { evento: "negado" })).toBe("/historico?dias=30&pessoa=bruno&evento=negado");
  expect(endereco(filtros, { pessoa: "", dias: 7 })).toBe("/historico");
  expect(endereco(filtros, { linha: 81 }, true)).toBe("/historico?dias=30&pessoa=bruno&antes=77&pagina=2&linha=81");
});

test("a central só recebe o que entende", () => {
  expect(perguntaDe(filtrosDe({ pessoa: "bruno", antes: "77", pagina: "2", linha: "80" })).toString()).toBe("dias=7&pessoa=bruno&antes=77");
});
