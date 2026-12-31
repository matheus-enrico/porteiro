import { AoInicio, Recado } from "@/components/Recado";
import { Topo } from "@/components/Topo";
import { lerEu } from "@/lib/servidor/central";

export default async function SemPermissao() {
  const eu = await lerEu();
  return (
    <div className="tela">
      <Topo quem={eu.tipo === "ok" ? eu.dados : undefined} />
      <Recado titulo="Sem permissão"><p>Esta tela não é da sua equipe.</p><AoInicio /></Recado>
    </div>
  );
}
