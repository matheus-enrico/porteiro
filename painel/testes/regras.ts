import type { ConteudoDasRegras, RegrasDaTela, Versao } from "@/lib/regras";

/** As regras da loja inventada, como a central as devolve. */
export const regrasDaLoja: ConteudoDasRegras = {
  fuso: "Europe/Lisbon", prazo_da_solicitacao_minutos: 30, chamadas_por_minuto: 60, reembolso_direto_por_dia: "1000.00",
  gastos: { tokens_por_pessoa_por_dia: 100000 },
  telas: {
    aprovacoes: ["direcao"], assistente: ["gerencia", "suporte"], bloqueios: ["seguranca"], gastos: ["auditoria", "gerencia"], historico: ["auditoria"],
    regras: ["direcao", "gerencia", "seguranca"],
  },
  aprovadores_das_regras: ["direcao", "seguranca"],
  equipes: {
    auditoria: {}, direcao: {},
    gerencia: {
      consultar_pedido: { ias: ["assistente", "claude-code", "codex"] },
      reembolsar_pedido: { ias: ["assistente", "claude-code"], valor_direto: "200.00", valor_com_aprovacao: "1000.00", aprovadores: "direcao" },
      ver_solicitacao: { ias: ["assistente", "claude-code"] },
    },
    seguranca: {},
    suporte: { consultar_pedido: { ias: ["assistente", "claude-code", "codex"] } },
  },
};

export const versao = (muda: Partial<Versao> = {}): Versao => ({
  numero: 1, resumo: "a1b2c3d4e5f6", origem: "arquivo", propostaPor: null, aprovadaPor: null, motivo: "As primeiras regras vieram do arquivo", mudancas: [],
  desde: "2026-12-31T08:00:00Z", ...muda,
});

export const daTela = (muda: Partial<RegrasDaTela> = {}): RegrasDaTela => ({
  versao: versao(), regras: regrasDaLoja, soPeloArquivo: ["fuso", "telas.regras", "aprovadores_das_regras"], proposta: null,
  pode: { propor: true, aprovar: false, negar: false, retirar: false }, fuso: "Europe/Lisbon", ...muda,
});
