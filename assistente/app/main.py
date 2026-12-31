from fastapi import FastAPI

# Pedido com mais de 1 MB é recusado: sem isto, o servidor guarda na memória o que vier.
app = FastAPI(max_body_size=1024 * 1024)


@app.get("/saude")
def saude() -> dict[str, str]:
    return {"situacao": "ok"}
