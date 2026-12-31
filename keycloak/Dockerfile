# O Keycloak já preparado (kc.sh build), com o login, as pessoas inventadas e as cores do projeto: assim ele sobe sem escrever em si mesmo.
FROM quay.io/keycloak/keycloak:26.8.3@sha256:d4b6ba7b426d96b94d4b47d631d6eaa435c86a4857785491522aec92c51bc222
COPY realm.json /opt/keycloak/data/import/porteiro.json
COPY tema /opt/keycloak/themes/porteiro
# As pastas nascem aqui para os volumes herdarem o dono.
RUN mkdir -p /opt/keycloak/data/h2 /opt/keycloak/data/tmp && /opt/keycloak/bin/kc.sh build --db=dev-file --features=resource-indicators
USER 1000
