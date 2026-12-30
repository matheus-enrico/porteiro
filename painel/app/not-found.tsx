import Link from "next/link";
import { Recado } from "@/components/Recado";
import { Topo } from "@/components/Topo";

export default function NaoExiste() {
  return (
    <div className="tela">
      <Topo />
      <Recado titulo="Esta página não existe"><p>Confira o endereço.</p><Link className="bt bt-nao" href="/" prefetch={false}>Ir para o início</Link></Recado>
    </div>
  );
}
