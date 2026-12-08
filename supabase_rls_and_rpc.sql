-- Execute este script no SQL Editor do seu projeto Supabase para blindar a tabela `licenses`,
-- adicionar Nome/Telefone do comprador e ativar a contagem anônima de acessos (Teste + Completo).

-- 1) Ativa RLS e remove leitura/escrita direta pela chave pública (anon/publishable)
ALTER TABLE public.licenses ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "allow_public_select" ON public.licenses;
DROP POLICY IF EXISTS "allow_public_update" ON public.licenses;

-- Colunas opcionais para identificar quem comprou a licença (preenchidas no Gerador de Licenças)
ALTER TABLE public.licenses ADD COLUMN IF NOT EXISTS customer_name TEXT;
ALTER TABLE public.licenses ADD COLUMN IF NOT EXISTS customer_phone TEXT;

-- 2) Tabelas de telemetria anônima (1 ping leve por dia ao abrir o app — sem dados pessoais)
CREATE TABLE IF NOT EXISTS public.dlnotes_app_installs (
    device_id TEXT PRIMARY KEY,
    app_version TEXT NOT NULL,
    edition TEXT NOT NULL DEFAULT 'teste',
    is_activated BOOLEAN NOT NULL DEFAULT FALSE,
    device_type TEXT NOT NULL DEFAULT 'celular',
    first_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    open_count INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS public.dlnotes_daily_pings (
    ping_date DATE NOT NULL DEFAULT CURRENT_DATE,
    device_id TEXT NOT NULL,
    app_version TEXT NOT NULL,
    edition TEXT NOT NULL DEFAULT 'teste',
    is_activated BOOLEAN NOT NULL DEFAULT FALSE,
    device_type TEXT NOT NULL DEFAULT 'celular',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (ping_date, device_id)
);

ALTER TABLE public.dlnotes_app_installs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.dlnotes_daily_pings ENABLE ROW LEVEL SECURITY;

-- 3) Função RPC segura (SECURITY DEFINER): valida e-mail + código, registra o aparelho e já marca como ativado
CREATE OR REPLACE FUNCTION public.activate_license(
    p_email TEXT,
    p_code TEXT,
    p_device_id TEXT
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
AS $$
DECLARE
    v_row RECORD;
    v_devices JSONB;
    v_max INT;
BEGIN
    SELECT id, active, max_devices, COALESCE(devices, '[]'::jsonb) AS devices
      INTO v_row
      FROM public.licenses
     WHERE lower(email) = lower(trim(p_email))
       AND upper(code) = upper(trim(p_code))
     LIMIT 1;

    IF NOT FOUND THEN
        RETURN jsonb_build_object('ok', false, 'message', 'E-mail ou código não encontrado.');
    END IF;

    IF NOT COALESCE(v_row.active, false) THEN
        RETURN jsonb_build_object('ok', false, 'message', 'Esta licença foi desativada.');
    END IF;

    v_devices := v_row.devices;
    v_max := COALESCE(v_row.max_devices, 4);

    IF NOT (v_devices ? p_device_id) THEN
        IF jsonb_array_length(v_devices) >= v_max THEN
            RETURN jsonb_build_object('ok', false, 'message', format('Limite de %s dispositivo(s) atingido para este código.', v_max));
        END IF;
        v_devices := v_devices || to_jsonb(p_device_id);
        UPDATE public.licenses SET devices = v_devices WHERE id = v_row.id;
    END IF;

    -- Marca imediatamente esse aparelho como ativado na tabela de acessos (sai da contagem de anônimos)
    UPDATE public.dlnotes_app_installs
       SET is_activated = TRUE, last_seen_at = NOW()
     WHERE device_id = p_device_id;

    RETURN jsonb_build_object('ok', true, 'message', 'Licença ativada com sucesso!');
END;
$$;

GRANT EXECUTE ON FUNCTION public.activate_license(TEXT, TEXT, TEXT) TO anon, authenticated;

-- 4) Função RPC pública para ping anônimo diário (chamada silenciosamente ao abrir o DL Notes)
CREATE OR REPLACE FUNCTION public.record_app_ping(
    p_device_id TEXT,
    p_app_version TEXT,
    p_edition TEXT,
    p_is_activated BOOLEAN,
    p_device_type TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF p_device_id IS NULL OR length(trim(p_device_id)) < 8 THEN
        RETURN;
    END IF;

    INSERT INTO public.dlnotes_app_installs (
        device_id, app_version, edition, is_activated, device_type, first_seen_at, last_seen_at, open_count
    )
    VALUES (
        trim(p_device_id),
        COALESCE(NULLIF(trim(p_app_version), ''), 'unknown'),
        COALESCE(NULLIF(trim(p_edition), ''), 'teste'),
        COALESCE(p_is_activated, FALSE),
        COALESCE(NULLIF(trim(p_device_type), ''), 'celular'),
        NOW(),
        NOW(),
        1
    )
    ON CONFLICT (device_id) DO UPDATE SET
        app_version = EXCLUDED.app_version,
        edition = EXCLUDED.edition,
        is_activated = EXCLUDED.is_activated,
        device_type = EXCLUDED.device_type,
        last_seen_at = NOW(),
        open_count = public.dlnotes_app_installs.open_count + 1;

    INSERT INTO public.dlnotes_daily_pings (
        ping_date, device_id, app_version, edition, is_activated, device_type
    )
    VALUES (
        CURRENT_DATE,
        trim(p_device_id),
        COALESCE(NULLIF(trim(p_app_version), ''), 'unknown'),
        COALESCE(NULLIF(trim(p_edition), ''), 'teste'),
        COALESCE(p_is_activated, FALSE),
        COALESCE(NULLIF(trim(p_device_type), ''), 'celular')
    )
    ON CONFLICT (ping_date, device_id) DO UPDATE SET
        app_version = EXCLUDED.app_version,
        edition = EXCLUDED.edition,
        is_activated = EXCLUDED.is_activated,
        device_type = EXCLUDED.device_type;
END;
$$;

GRANT EXECUTE ON FUNCTION public.record_app_ping(TEXT, TEXT, TEXT, BOOLEAN, TEXT) TO anon, authenticated;

-- 5) Views prontas para o painel do Supabase e para o Gerador de Licenças (com security_invoker = true e bloqueadas para anon/authenticated)
CREATE OR REPLACE VIEW public.dlnotes_stats_resumo
WITH (security_invoker = true) AS
SELECT
    count(*)::INT AS total_aparelhos_unicos,
    count(*) FILTER (WHERE last_seen_at >= NOW() - INTERVAL '24 hours')::INT AS ativos_24h,
    count(*) FILTER (WHERE last_seen_at >= NOW() - INTERVAL '7 days')::INT AS ativos_7d,
    count(*) FILTER (WHERE last_seen_at >= NOW() - INTERVAL '30 days')::INT AS ativos_30d,
    count(*) FILTER (WHERE is_activated = TRUE)::INT AS ativados,
    count(*) FILTER (WHERE is_activated = FALSE)::INT AS em_teste_nao_ativados,
    count(*) FILTER (WHERE device_type = 'celular')::INT AS celulares,
    count(*) FILTER (WHERE device_type = 'tablet')::INT AS tablets
FROM public.dlnotes_app_installs;

CREATE OR REPLACE VIEW public.dlnotes_aparelhos_detalhes
WITH (security_invoker = true) AS
SELECT
    i.device_id,
    CASE WHEN i.is_activated THEN 'Ativado' ELSE 'Em teste (anônimo)' END AS status,
    COALESCE(l.customer_name, '') AS nome_cliente,
    COALESCE(l.customer_phone, '') AS telefone_cliente,
    COALESCE(l.email, '') AS email_licenca,
    i.app_version AS versao,
    i.device_type AS tipo_tela,
    i.open_count AS acessos,
    i.first_seen_at AS primeiro_acesso,
    i.last_seen_at AS ultimo_acesso
FROM public.dlnotes_app_installs i
LEFT JOIN LATERAL (
    SELECT email, customer_name, customer_phone
    FROM public.licenses
    WHERE devices IS NOT NULL
      AND devices ? i.device_id
    LIMIT 1
) l ON TRUE
ORDER BY i.last_seen_at DESC;

-- Revoga leitura pública nas views (somente o painel do Supabase e sua service_role key no Gerador conseguem ler)
REVOKE ALL ON public.dlnotes_stats_resumo FROM anon, authenticated;
REVOKE ALL ON public.dlnotes_aparelhos_detalhes FROM anon, authenticated;
