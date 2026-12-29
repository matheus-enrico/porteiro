import type { NextConfig } from "next";

// O que o navegador aceita em qualquer página: só o que vem do próprio projeto, e nunca dentro de outro site.
// Usa algo de fora (imagem, login em outro endereço)? Acrescente só aquele endereço, na linha certa.
// 'unsafe-inline' fica porque as páginas saem prontas do servidor; um código por visita obrigaria a montar todas na hora.
const politica = [
  "default-src 'self'",
  `script-src 'self' 'unsafe-inline'${process.env.NODE_ENV === "development" ? " 'unsafe-eval'" : ""}`,
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data: blob:",
  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self'",
  "frame-ancestors 'none'",
].join("; ");

const nextConfig: NextConfig = {
  // Liga o forbidden(): sem permissão responde 403 de verdade, e não uma página 200 que diz "não".
  experimental: { authInterrupts: true },
  poweredByHeader: false,
  headers: () => [
    {
      source: "/(.*)",
      headers: [
        { key: "Content-Security-Policy", value: politica },
        { key: "X-Content-Type-Options", value: "nosniff" },
      ],
    },
  ],
};

export default nextConfig;
