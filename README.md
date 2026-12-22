<div align="center">

# GabiKids · API de e-commerce

**Backend da loja de moda infantil GabiKids, em produção para cliente**

![Java](https://img.shields.io/badge/Java_17-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot_3.5-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL_16-4169E1?style=for-the-badge&logo=postgresql&logoColor=white)
![RabbitMQ](https://img.shields.io/badge/RabbitMQ-FF6600?style=for-the-badge&logo=rabbitmq&logoColor=white)
![Mercado Pago](https://img.shields.io/badge/Mercado_Pago-00B1EA?style=for-the-badge&logo=mercadopago&logoColor=white)

[![CI](https://github.com/eduardo-Ciudad/ecommerce/actions/workflows/ci.yml/badge.svg)](https://github.com/eduardo-Ciudad/ecommerce/actions/workflows/ci.yml)
![Status](https://img.shields.io/badge/status-em_produção-16A34A?style=flat-square)

[Loja](https://www.gabikidstore.com) · [Frontend](https://github.com/eduardo-Ciudad/ecommerce-vanilla-frontend) · [CiudadLab](https://ciudadlab.com.br)

</div>

<br>

<table align="center">
  <tr>
    <td align="center"><strong>900+</strong><br><sub>testes automatizados</sub></td>
    <td align="center"><strong>49</strong><br><sub>migrations Flyway</sub></td>
    <td align="center"><strong>6</strong><br><sub>integrações externas</sub></td>
    <td align="center"><strong>1</strong><br><sub>estoque para site e loja física</sub></td>
  </tr>
</table>

## Sobre

API REST da loja de roupas infantis GabiKids, em produção em [gabikidstore.com](https://www.gabikidstore.com). Cobre a loja virtual de ponta a ponta (catálogo, carrinho, frete, cupons e pagamento), a integração com o ERP Bling e as vendas feitas no balcão da loja física. Projeto desenvolvido por mim pela [CiudadLab](https://ciudadlab.com.br).

**O problema.** Antes do site, a loja vendia só pelo Instagram e pelo WhatsApp. Cada cliente precisava perguntar foto, tamanho e cor, e a dona respondia tudo à mão. Vendas se perdiam na demora. O estoque já ficava no Bling, então o site precisava conversar com ele em vez de criar um segundo controle.

## Funcionalidades

| Área | O que faz |
|---|---|
| **Catálogo** | Sincronizado com o Bling, categorias em dois níveis, várias imagens por produto e variações com tamanho, cor, SKU e GTIN |
| **Compra** | Carrinho persistente, endereços, frete em tempo real pelos Correios (PAC e SEDEX) e cupons de desconto |
| **Pagamento** | Pix pelo Mercado Pago e cartão pela InfinitePay ou pelo Mercado Pago, com retomada do pagamento enquanto o pedido estiver pendente |
| **Bling** | OAuth2 com tokens criptografados, sincronização de categorias, produtos e imagens, envio de cada pedido pago com baixa de estoque e reenvio manual |
| **Loja física** | Venda no balcão com dinheiro, Pix, maquininha, link de pagamento ou fiado, no mesmo estoque do site |
| **Recuperação** | Lista de pedidos não pagos, modelo de mensagem e registro do contato feito por WhatsApp ou e-mail |
| **Administração** | Dashboard com faturamento por canal, pedidos, cupons, produtos e busca exata por SKU e GTIN |
| **Google** | Feed XML de produtos para o Merchant Center e login com Google |
| **Contas** | Cadastro com verificação de e-mail, access e refresh token, recuperação e troca de senha, papéis ADMIN e CLIENT |

## Decisões técnicas

**Pagamento não espera o Bling.** Quando um pagamento é aprovado, o pedido publica o evento `order.paid` no RabbitMQ depois do commit da transação. O `BlingOrderSyncConsumer` consome a fila `bling.order-sync`: se o Bling estiver fora, a mensagem passa por filas de espera crescente (30 segundos, 2, 10 e 30 minutos) antes de cada nova tentativa. Depois de 5 falhas, o pedido fica como `FAILED` e pode ser reenviado pelo admin. Um scheduler de segurança ainda varre os pedidos parados, e o `numeroLoja` garante que o mesmo pedido nunca entra duas vezes no Bling.

**Estoque sem venda duplicada.** A variação de produto usa lock otimista (`@Version`) e as operações críticas do pedido usam `PESSIMISTIC_WRITE`. Um pedido pendente reserva o estoque por 30 minutos, e um scheduler libera os pedidos expirados.

**Status do pedido com regras.** As transições permitidas (`PENDING → PAID → SHIPPED → DELIVERED`, com cancelamento só antes do envio) ficam no próprio enum, e qualquer outra mudança é recusada.

**Webhooks confiáveis.** O webhook do Mercado Pago valida a assinatura HMAC SHA256, confere o valor pago com o valor do pedido e é idempotente. Na InfinitePay, webhook e página de retorno passam pelo mesmo ponto de confirmação, que só marca o pedido como pago depois do `payment_check` no servidor.

**Segredos e abuso.** Os tokens OAuth do Bling são criptografados com AES GCM num `AttributeConverter` do JPA. O rate limit é por IP (Bucket4j e Caffeine), e o cabeçalho de IP só é aceito quando vem de um proxy confiável.

## Arquitetura

```mermaid
flowchart LR
    FE[Frontend<br>Vercel] -->|HTTPS| NG[Nginx]
    NG --> API[API Spring Boot<br>Docker na VPS]
    API --> DB[(PostgreSQL 16)]
    API -->|order.paid| MQ[[RabbitMQ]]
    MQ --> BL[Bling ERP]
    API --> PG[Mercado Pago<br>InfinitePay]
    API --> CO[Correios]
    API --> R2[Cloudflare R2]
```

| Fila | Papel |
|---|---|
| `bling.order-sync` | Envio do pedido pago ao Bling |
| `bling.order-sync.retry` | Espera de 30 segundos após a 1ª falha |
| `bling.order-sync.retry.2m` | Espera de 2 minutos após a 2ª falha |
| `bling.order-sync.retry.10m` | Espera de 10 minutos após a 3ª falha |
| `bling.order-sync.retry.30m` | Espera de 30 minutos após a 4ª falha |
| `bling.order-sync.dlq` | Mensagens inválidas ou rejeitadas 10 vezes por erro inesperado, para análise |

```
src/main/java/com/eduardo/ecomerce
├── controller        Endpoints REST
├── application/port  Portas de saída, como o publicador de eventos do pedido
├── domain            Entidades JPA e repositories
├── dto               Entrada e saída da API
├── email             E-mails transacionais assíncronos
├── infra
│   ├── bling         Cliente da API v3 do Bling
│   ├── infinitepay   Checkout e confirmação da InfinitePay
│   ├── messaging     Topologia, publisher e consumer do RabbitMQ
│   ├── google        Verificação do ID token do Google
│   ├── payment       Validação de assinatura do webhook
│   ├── persistence   Criptografia AES GCM
│   ├── security      JWT, Spring Security, rate limit
│   └── shipping      Cliente dos Correios
└── service
    ├── bling         Montagem e envio dos pedidos ao Bling
    ├── payment       Checkout da InfinitePay
    ├── recovery      Recuperação de pedidos não pagos
    └── feed          Feed do Google Merchant
```

## Stack

| Camada | Tecnologias |
|---|---|
| Base | Java 17, Spring Boot 3.5, Spring Data JPA, Spring Security |
| Dados | PostgreSQL 16, Flyway (49 migrations) |
| Mensageria | RabbitMQ 4 com Spring AMQP |
| Integrações | Mercado Pago SDK, InfinitePay, API v3 do Bling, Correios, Google API Client |
| Arquivos | AWS SDK S3 no Cloudflare R2, Thumbnailator |
| Segurança | JJWT, Bucket4j, Caffeine |
| Qualidade | JUnit 5, Mockito, MockWebServer, GitHub Actions |
| Infra | Docker Compose, Nginx, VPS |

## Como rodar

**Com Docker** (API, PostgreSQL e RabbitMQ)

```bash
git clone https://github.com/eduardo-Ciudad/ecommerce.git
cd ecommerce
cp .env.example .env
docker compose up --build
```

A API sobe em `http://localhost:8081` e as migrations rodam sozinhas.

**Sem Docker** (Java 17, PostgreSQL com o banco `ecommerce_db` e um RabbitMQ local)

```bash
./mvnw spring-boot:run
```

Nesse caso a API sobe em `http://localhost:8080`. O envio ao Bling e a InfinitePay vêm desligados por padrão (`BLING_ORDERS_ENABLED=false`, `INFINITEPAY_ENABLED=false`), para o projeto rodar sem essas contas.

<details>
<summary><strong>Variáveis de ambiente</strong></summary>

<br>

Todas estão no [`.env.example`](.env.example), agrupadas por integração.

| Grupo | Variáveis |
|---|---|
| Banco | `DB_USERNAME`, `DB_PASSWORD` |
| Segurança | `JWT_SECRET`, `APP_ENCRYPTION_KEY`, `TRUSTED_PROXIES`, `CORS_ORIGINS`, `FRONTEND_URL`, `GOOGLE_CLIENT_ID` |
| RabbitMQ | `RABBITMQ_USER`, `RABBITMQ_PASSWORD` |
| Mercado Pago | `MP_ACCESS_TOKEN`, `MP_WEBHOOK_SECRET`, `MP_NOTIFICATION_URL` |
| InfinitePay | `INFINITEPAY_*` |
| Storage (R2) | `STORAGE_ENDPOINT`, `STORAGE_ACCESS_KEY`, `STORAGE_SECRET_KEY`, `STORAGE_BUCKET`, `STORAGE_PUBLIC_URL` |
| E-mail | `MAIL_USERNAME`, `MAIL_PASSWORD`, `ADMIN_NOTIFICATION_EMAIL` |
| Correios | `CORREIOS_*` |
| Bling | `BLING_*` (OAuth) e `BLING_ORDERS_*` (envio de pedidos e venda no balcão) |

</details>

<details>
<summary><strong>Endpoints principais</strong></summary>

<br>

A documentação completa fica em `/swagger-ui.html` com a aplicação rodando.

| Área | Rotas |
|---|---|
| Autenticação | `POST /auth/register`, `/auth/login`, `/auth/google`, `/auth/refresh`, `/auth/forgot-password`, `/auth/reset-password`, `/auth/change-password` · `GET /auth/verify-email` |
| Catálogo | `GET /categories`, `GET /products`, `GET /products/{id}` · CRUD de produtos, variações e imagens (ADMIN) |
| Carrinho e endereços | `/cart`, `/cart/items`, `/addresses` |
| Frete | `GET /shipping/calculate` |
| Cupons | `GET /coupons/validate` · CRUD em `/coupons` (ADMIN) |
| Pedidos | `POST /orders`, `GET /orders`, `PUT /orders/{id}/cancel` |
| Pagamento | `POST /payments/process`, `POST /payments/webhook` · `POST /payments/infinitepay/checkout`, `/webhook`, `/confirm` |
| Admin | `GET /admin/stats`, `GET /orders/admin`, `POST /orders/admin/local-sales`, `POST /orders/admin/{id}/bling/resend` |
| Recuperação | `GET /admin/recovery/orders`, `GET /admin/recovery/orders/{id}/template`, `POST /admin/recovery/orders/{id}/contacts`, `/email` |
| Bling | `GET /bling/authorize`, `GET /bling/callback`, `POST /bling/sync/categories`, `POST /bling/sync/products` |
| Google | `GET /feeds/google.xml` |

</details>

## Testes

```bash
./mvnw test
```

São mais de 900 testes em mais de 70 classes, cobrindo as regras de pedido, estoque, pagamento (Mercado Pago e InfinitePay), cupons, venda no balcão, fila e envio ao Bling, recuperação de pedidos, frete, login com Google e as regras de autorização de cada rota. As chamadas HTTP aos serviços externos são testadas com MockWebServer.

O CI no GitHub Actions roda `mvn verify` contra um PostgreSQL 16 a cada push e pull request na `main`.

<br>

<div align="center">

Feito por **Eduardo** na [CiudadLab](https://ciudadlab.com.br) · [LinkedIn](https://www.linkedin.com/in/eduardociudadf) · [GitHub](https://github.com/eduardo-Ciudad)

</div>
