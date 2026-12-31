import { AoInicio, Recado } from "@/components/Recado";
import { Topo } from "@/components/Topo";

export default function NaoExiste() {
  return (
    <div className="tela">
      <Topo />
      <Recado titulo="Esta página não existe"><p>Confira o endereço.</p><AoInicio /></Recado>
    </div>
  );
}
