"use client";

import { Aviso } from "@/components/Recado";
import { Topo } from "@/components/Topo";

export default function Erro() {
  return (
    <div className="tela">
      <Topo />
      <Aviso tentar="">Sistema fora do ar, tente de novo</Aviso>
    </div>
  );
}
