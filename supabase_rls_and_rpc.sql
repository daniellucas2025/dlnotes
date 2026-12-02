-- Execute este script no SQL Editor do seu projeto Supabase para blindar a tabela `licenses`
-- 1) Ativa RLS e remove leitura/escrita direta pela chave pública (anon/publishable)
ALTER TABLE public.licenses ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "allow_public_select" ON public.licenses;
DROP POLICY IF EXISTS "allow_public_update" ON public.licenses;

-- 2) Função RPC segura (SECURITY DEFINER): valida e-mail + código e registra o aparelho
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

    RETURN jsonb_build_object('ok', true, 'message', 'Licença ativada com sucesso!');
END;
$$;

GRANT EXECUTE ON FUNCTION public.activate_license(TEXT, TEXT, TEXT) TO anon, authenticated;
