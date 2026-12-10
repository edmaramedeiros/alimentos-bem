-- Campanhas de sorteio: no periodo informado, as vendas (nao canceladas) sao somadas por
-- telefone do cliente e cada "valor do cupom" atingido vira um numero de cupom.
CREATE TABLE raffle (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name                 VARCHAR(150)   NOT NULL,
    start_date           DATE           NOT NULL,
    end_date             DATE           NOT NULL,
    coupon_value         NUMERIC(10, 2) NOT NULL CHECK (coupon_value > 0),
    created_by           UUID           NOT NULL REFERENCES app_user (id),
    -- Preenchido no primeiro sorteio: a partir dai os cupons ficam congelados em
    -- raffle_participant e mudancas em vendas nao alteram mais a numeracao.
    coupons_generated_at TIMESTAMPTZ,
    created_at           TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CHECK (end_date >= start_date)
);

-- Uma linha por telefone participante, com a faixa de numeros de cupom que ele recebeu
-- (first_coupon..last_coupon), em vez de uma linha por cupom.
CREATE TABLE raffle_participant (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    raffle_id      UUID           NOT NULL REFERENCES raffle (id) ON DELETE CASCADE,
    phone          VARCHAR(20)    NOT NULL,
    customer_name  VARCHAR(150)   NOT NULL,
    total_amount   NUMERIC(12, 2) NOT NULL,
    first_coupon   INTEGER        NOT NULL,
    last_coupon    INTEGER        NOT NULL,
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    UNIQUE (raffle_id, phone)
);

CREATE INDEX idx_raffle_participant_raffle ON raffle_participant (raffle_id);

CREATE TABLE raffle_draw (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    raffle_id      UUID         NOT NULL REFERENCES raffle (id) ON DELETE CASCADE,
    coupon_number  INTEGER      NOT NULL,
    phone          VARCHAR(20)  NOT NULL,
    customer_name  VARCHAR(150) NOT NULL,
    drawn_by       UUID         NOT NULL REFERENCES app_user (id),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (raffle_id, coupon_number)
);

CREATE INDEX idx_raffle_draw_raffle ON raffle_draw (raffle_id);
