import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "Porteiro",
  description: "O que cada IA pediu, o que foi decidido e por quê",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="pt-BR">
      <body>{children}</body>
    </html>
  );
}
