import hashlib
import hmac
import json
import os
import threading
import tkinter as tk
from tkinter import messagebox, ttk
import urllib.error
import urllib.parse
import urllib.request

SECRET = b"DLN_2026_OFFLINE_LICENSE_SECRET_KEY_V1"
DEFAULT_SUPABASE_URL = "https://kleusodcbivacifzlffp.supabase.co"
DEFAULT_SUPABASE_KEY = "sb_publishable_FT0RV-Rv8R_KCAU-YgkZkA_DvEt4SVA"
CONFIG_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "supabase_license_config.json")


def gerar_codigo(email: str) -> str:
    norm = email.strip().lower().encode("utf-8")
    digest = hmac.new(SECRET, norm, hashlib.sha256).hexdigest().upper()[:12]
    return f"DLN-{digest[0:4]}-{digest[4:8]}-{digest[8:12]}"


def load_config() -> dict:
    if os.path.exists(CONFIG_FILE):
        try:
            with open(CONFIG_FILE, "r", encoding="utf-8") as f:
                return json.load(f)
        except Exception:
            pass
    return {"url": DEFAULT_SUPABASE_URL, "key": DEFAULT_SUPABASE_KEY}


def save_config(url: str, key: str):
    with open(CONFIG_FILE, "w", encoding="utf-8") as f:
        json.dump({"url": url.strip(), "key": key.strip()}, f, indent=2)


def supabase_request(url_base: str, api_key: str, path: str, method: str = "GET", payload=None, extra_headers=None):
    url = f"{url_base.rstrip('/')}{path}"
    headers = {
        "apikey": api_key,
        "Authorization": f"Bearer {api_key}",
        "Content-Type": "application/json",
    }
    if extra_headers:
        headers.update(extra_headers)
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=12) as resp:
            body = resp.read().decode("utf-8")
            return resp.status, (json.loads(body) if body.strip() else None)
    except urllib.error.HTTPError as e:
        err_body = e.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"HTTP {e.code}: {err_body}")


class LicenseGeneratorApp:
    def __init__(self, root: tk.Tk):
        self.root = root
        self.root.title("DL Notes — Gerador de Licenças & Supabase")
        self.root.geometry("1100x660")
        self.root.configure(bg="#0B1120")

        cfg = load_config()
        self.url_var = tk.StringVar(value=cfg.get("url", DEFAULT_SUPABASE_URL))
        self.key_var = tk.StringVar(value=cfg.get("key", DEFAULT_SUPABASE_KEY))
        self.name_var = tk.StringVar()
        self.phone_var = tk.StringVar()
        self.email_var = tk.StringVar()
        self.code_var = tk.StringVar(value="DLN-XXXX-XXXX-XXXX")
        self.max_dev_var = tk.IntVar(value=4)
        self.status_var = tk.StringVar(value="Pronto para gerar e sincronizar com o Supabase.")

        self.email_var.trace_add("write", self._on_email_change)
        self._build_ui()
        self.refresh_list()

    def _build_ui(self):
        style = ttk.Style()
        style.theme_use("clam")
        style.configure("Treeview", background="#111827", foreground="#F3F4F6", fieldbackground="#111827", rowheight=28, borderwidth=0)
        style.configure("Treeview.Heading", background="#1E293B", foreground="#38BDF8", font=("Segoe UI", 9, "bold"))
        style.map("Treeview", background=[("selected", "#1D4ED8")])

        # Top header
        hdr = tk.Frame(self.root, bg="#0F172A", pady=14, padx=20)
        hdr.pack(fill="x")
        tk.Label(hdr, text="DL Notes • Central de Licenças", font=("Segoe UI", 16, "bold"), fg="#F8FAFC", bg="#0F172A").pack(side="left")
        tk.Button(hdr, text="⚙ Configurar Supabase", command=self.open_config_dialog, bg="#1E293B", fg="#38BDF8",
                  relief="flat", padx=12, pady=6, cursor="hand2", font=("Segoe UI", 9, "bold")).pack(side="right")
        tk.Button(hdr, text="📊 Ver Acessos (Teste & Ativos)", command=self.open_analytics_dialog, bg="#0F766E", fg="#F0FDFA",
                  relief="flat", padx=12, pady=6, cursor="hand2", font=("Segoe UI", 9, "bold")).pack(side="right", padx=(0, 8))

        main = tk.Frame(self.root, bg="#0B1120", padx=18, pady=14)
        main.pack(fill="both", expand=True)

        # Left panel: Generator card
        left = tk.Frame(main, bg="#111827", padx=18, pady=18, highlightbackground="#1F2937", highlightthickness=1)
        left.pack(side="left", fill="y", padx=(0, 14))

        tk.Label(left, text="Nova Licença", font=("Segoe UI", 13, "bold"), fg="#38BDF8", bg="#111827").pack(anchor="w", pady=(0, 12))

        tk.Label(left, text="Nome do comprador (opcional):", font=("Segoe UI", 9, "bold"), fg="#CBD5E1", bg="#111827").pack(anchor="w")
        tk.Entry(left, textvariable=self.name_var, font=("Segoe UI", 10), bg="#0F172A", fg="#F8FAFC",
                 insertbackground="#38BDF8", relief="flat", width=32).pack(fill="x", ipady=6, pady=(4, 10))

        tk.Label(left, text="Telefone / WhatsApp (opcional):", font=("Segoe UI", 9, "bold"), fg="#CBD5E1", bg="#111827").pack(anchor="w")
        tk.Entry(left, textvariable=self.phone_var, font=("Segoe UI", 10), bg="#0F172A", fg="#F8FAFC",
                 insertbackground="#38BDF8", relief="flat", width=32).pack(fill="x", ipady=6, pady=(4, 10))

        tk.Label(left, text="E-mail do comprador:", font=("Segoe UI", 9, "bold"), fg="#CBD5E1", bg="#111827").pack(anchor="w")
        email_entry = tk.Entry(left, textvariable=self.email_var, font=("Segoe UI", 11), bg="#0F172A", fg="#F8FAFC",
                               insertbackground="#38BDF8", relief="flat", width=32)
        email_entry.pack(fill="x", ipady=7, pady=(4, 12))

        tk.Label(left, text="Código gerado (HMAC-SHA256):", font=("Segoe UI", 9, "bold"), fg="#CBD5E1", bg="#111827").pack(anchor="w")
        code_box = tk.Label(left, textvariable=self.code_var, font=("Consolas", 14, "bold"), fg="#38BDF8", bg="#0F172A",
                            pady=10, padx=10)
        code_box.pack(fill="x", pady=(4, 12))

        dev_row = tk.Frame(left, bg="#111827")
        dev_row.pack(fill="x", pady=(0, 14))
        tk.Label(dev_row, text="Máx. aparelhos:", font=("Segoe UI", 9, "bold"), fg="#CBD5E1", bg="#111827").pack(side="left")
        for n in (1, 2, 3, 4, 5):
            tk.Radiobutton(dev_row, text=str(n), variable=self.max_dev_var, value=n, bg="#111827", fg="#F8FAFC",
                           selectcolor="#1E293B", activebackground="#111827", activeforeground="#38BDF8").pack(side="left", padx=4)

        tk.Button(left, text="🚀 Gerar e Sincronizar no Supabase", command=self.sync_license,
                  bg="#0284C7", fg="#FFFFFF", relief="flat", pady=10, cursor="hand2",
                  font=("Segoe UI", 10, "bold")).pack(fill="x", pady=(0, 8))

        btn_row = tk.Frame(left, bg="#111827")
        btn_row.pack(fill="x", pady=(0, 8))
        tk.Button(btn_row, text="📋 Copiar Código", command=self.copy_code, bg="#1E293B", fg="#E2E8F0",
                  relief="flat", pady=7, cursor="hand2", font=("Segoe UI", 9, "bold")).pack(side="left", fill="x", expand=True, padx=(0, 4))
        tk.Button(btn_row, text="💬 Copiar Msg Cliente", command=self.copy_client_msg, bg="#16A34A", fg="#FFFFFF",
                  relief="flat", pady=7, cursor="hand2", font=("Segoe UI", 9, "bold")).pack(side="left", fill="x", expand=True, padx=(4, 0))

        # Right panel: Supabase list
        right = tk.Frame(main, bg="#111827", padx=16, pady=16, highlightbackground="#1F2937", highlightthickness=1)
        right.pack(side="right", fill="both", expand=True)

        top_r = tk.Frame(right, bg="#111827")
        top_r.pack(fill="x", pady=(0, 10))
        tk.Label(top_r, text="Licenças no Supabase", font=("Segoe UI", 12, "bold"), fg="#F8FAFC", bg="#111827").pack(side="left")
        tk.Button(top_r, text="🔄 Atualizar", command=self.refresh_list, bg="#1E293B", fg="#38BDF8",
                  relief="flat", padx=10, pady=4, cursor="hand2", font=("Segoe UI", 9, "bold")).pack(side="right")

        cols = ("name", "phone", "email", "code", "status", "devices")
        self.tree = ttk.Treeview(right, columns=cols, show="headings", selectmode="browse")
        self.tree.heading("name", text="Nome")
        self.tree.heading("phone", text="Telefone")
        self.tree.heading("email", text="E-mail")
        self.tree.heading("code", text="Código")
        self.tree.heading("status", text="Status")
        self.tree.heading("devices", text="Aparelhos")
        self.tree.column("name", width=135)
        self.tree.column("phone", width=115)
        self.tree.column("email", width=185)
        self.tree.column("code", width=145)
        self.tree.column("status", width=65, anchor="center")
        self.tree.column("devices", width=75, anchor="center")
        self.tree.bind("<<TreeviewSelect>>", self._on_tree_select)
        self.tree.pack(fill="both", expand=True)

        actions_r = tk.Frame(right, bg="#111827", pady=8)
        actions_r.pack(fill="x")
        tk.Button(actions_r, text="⏯ Ativar / Desativar", command=self.toggle_selected_active,
                  bg="#1E293B", fg="#FBBF24", relief="flat", padx=10, pady=6, cursor="hand2", font=("Segoe UI", 9, "bold")).pack(side="left", padx=(0, 8))
        tk.Button(actions_r, text="📱 Resetar Aparelhos", command=self.reset_selected_devices,
                  bg="#1E293B", fg="#38BDF8", relief="flat", padx=10, pady=6, cursor="hand2", font=("Segoe UI", 9, "bold")).pack(side="left", padx=(0, 8))
        tk.Button(actions_r, text="🗑 Excluir Licença", command=self.delete_selected_license,
                  bg="#7F1D1D", fg="#FCA5A5", relief="flat", padx=10, pady=6, cursor="hand2", font=("Segoe UI", 9, "bold")).pack(side="left")

        # Bottom status bar
        tk.Label(self.root, textvariable=self.status_var, font=("Segoe UI", 9), fg="#94A3B8", bg="#0F172A",
                 anchor="w", padx=18, pady=8).pack(fill="x", side="bottom")

    def _on_email_change(self, *_):
        em = self.email_var.get().strip()
        if "@" in em and "." in em:
            self.code_var.set(gerar_codigo(em))
        else:
            self.code_var.set("DLN-XXXX-XXXX-XXXX")

    def copy_code(self):
        code = self.code_var.get()
        if "XXXX" in code:
            messagebox.showwarning("Aviso", "Digite um e-mail válido primeiro.")
            return
        self.root.clipboard_clear()
        self.root.clipboard_append(code)
        self.status_var.set(f"Código {code} copiado!")

    def copy_client_msg(self):
        em = self.email_var.get().strip().lower()
        code = self.code_var.get()
        if "XXXX" in code:
            messagebox.showwarning("Aviso", "Digite um e-mail válido primeiro.")
            return
        msg = (
            f"Olá! Sua licença do *DL Notes Completo* foi liberada:\n\n"
            f"📧 E-mail: {em}\n"
            f"🔑 Código: {code}\n\n"
            f"No app, vá em *Configurações > Licença & Ativação > Ativar* e informe esse e-mail e código."
        )
        self.root.clipboard_clear()
        self.root.clipboard_append(msg)
        self.status_var.set(f"Mensagem pronta para {em} copiada!")

    def _on_tree_select(self, *_):
        sel = self.tree.selection()
        if not sel:
            return
        vals = self.tree.item(sel[0], "values")
        if len(vals) >= 3:
            self.name_var.set(vals[0])
            self.phone_var.set(vals[1])
            self.email_var.set(vals[2])

    def sync_license(self):
        em = self.email_var.get().strip().lower()
        name = self.name_var.get().strip()
        phone = self.phone_var.get().strip()
        if "@" not in em or "." not in em:
            messagebox.showwarning("E-mail inválido", "Informe um e-mail válido do comprador.")
            return
        code = gerar_codigo(em)
        max_dev = self.max_dev_var.get()
        self.status_var.set(f"Sincronizando {em} com o Supabase...")

        def worker():
            try:
                url_base = self.url_var.get().strip()
                key = self.key_var.get().strip()
                enc_email = urllib.parse.quote(em)
                _, existing = supabase_request(url_base, key, f"/rest/v1/licenses?email=ilike.{enc_email}&select=id,code")
                if existing:
                    row_id = existing[0]["id"]
                    payload = {"code": code, "active": True, "max_devices": max_dev}
                    if name:
                        payload["customer_name"] = name
                    if phone:
                        payload["customer_phone"] = phone
                    supabase_request(
                        url_base, key, f"/rest/v1/licenses?id=eq.{row_id}", method="PATCH",
                        payload=payload
                    )
                    msg = f"Licença atualizada no Supabase para {name or em} ({code})!"
                else:
                    payload = {
                        "email": em,
                        "code": code,
                        "active": True,
                        "max_devices": max_dev,
                        "devices": [],
                        "customer_name": name or None,
                        "customer_phone": phone or None,
                    }
                    supabase_request(
                        url_base, key, "/rest/v1/licenses", method="POST",
                        payload=payload,
                        extra_headers={"Prefer": "return=representation"}
                    )
                    msg = f"Licença criada no Supabase para {name or em} ({code})!"
                self.root.after(0, lambda: (self.status_var.set(msg), self.refresh_list()))
            except Exception as exc:
                self.root.after(0, lambda: (self.status_var.set(f"Erro: {exc}"), messagebox.showerror("Erro Supabase", str(exc))))

        threading.Thread(target=worker, daemon=True).start()

    def refresh_list(self):
        self.status_var.set("Carregando licenças do Supabase...")

        def worker():
            try:
                _, rows = supabase_request(self.url_var.get(), self.key_var.get(), "/rest/v1/licenses?select=*&order=id.desc&limit=100")
                def update_ui():
                    for item in self.tree.get_children():
                        self.tree.delete(item)
                    for r in (rows or []):
                        devs = r.get("devices") or []
                        max_d = r.get("max_devices", 2)
                        st = "Ativa" if r.get("active", False) else "Inativa"
                        self.tree.insert(
                            "", "end", iid=str(r["id"]),
                            values=(
                                r.get("customer_name") or "",
                                r.get("customer_phone") or "",
                                r.get("email", ""),
                                r.get("code", ""),
                                st,
                                f"{len(devs)}/{max_d}"
                            )
                        )
                    self.status_var.set(f"{len(rows or [])} licença(s) carregada(s) do Supabase.")
                self.root.after(0, update_ui)
            except Exception as exc:
                self.root.after(0, lambda: self.status_var.set(f"Falha ao listar Supabase (verifique RLS/Key): {exc}"))

        threading.Thread(target=worker, daemon=True).start()

    def toggle_selected_active(self):
        sel = self.tree.selection()
        if not sel:
            return
        row_id = sel[0]
        cur_status = self.tree.item(row_id, "values")[4]
        new_active = cur_status != "Ativa"

        def worker():
            try:
                supabase_request(self.url_var.get(), self.key_var.get(), f"/rest/v1/licenses?id=eq.{row_id}", method="PATCH", payload={"active": new_active})
                self.root.after(0, self.refresh_list)
            except Exception as exc:
                self.root.after(0, lambda: messagebox.showerror("Erro", str(exc)))

        threading.Thread(target=worker, daemon=True).start()

    def reset_selected_devices(self):
        sel = self.tree.selection()
        if not sel:
            return
        row_id = sel[0]

        def worker():
            try:
                supabase_request(self.url_var.get(), self.key_var.get(), f"/rest/v1/licenses?id=eq.{row_id}", method="PATCH", payload={"devices": []})
                self.root.after(0, self.refresh_list)
            except Exception as exc:
                self.root.after(0, lambda: messagebox.showerror("Erro", str(exc)))

        threading.Thread(target=worker, daemon=True).start()

    def delete_selected_license(self):
        sel = self.tree.selection()
        if not sel:
            return
        row_id = sel[0]
        email = self.tree.item(row_id, "values")[2]
        if not messagebox.askyesno("Excluir Licença", f"Tem certeza que deseja excluir permanentemente a licença de:\n\n{email}?"):
            return
        self.status_var.set(f"Excluindo licença de {email}...")

        def worker():
            try:
                supabase_request(self.url_var.get(), self.key_var.get(), f"/rest/v1/licenses?id=eq.{row_id}", method="DELETE")
                self.root.after(0, lambda: (self.status_var.set(f"Licença de {email} excluída!"), self.refresh_list()))
            except Exception as exc:
                self.root.after(0, lambda: messagebox.showerror("Erro ao excluir", str(exc)))

        threading.Thread(target=worker, daemon=True).start()

    def open_config_dialog(self):
        dlg = tk.Toplevel(self.root)
        dlg.title("Configurar Supabase")
        dlg.geometry("460x220")
        dlg.configure(bg="#111827")
        tk.Label(dlg, text="URL do Projeto Supabase:", fg="#CBD5E1", bg="#111827", font=("Segoe UI", 9, "bold")).pack(anchor="w", padx=16, pady=(14, 2))
        tk.Entry(dlg, textvariable=self.url_var, bg="#0F172A", fg="#F8FAFC", relief="flat").pack(fill="x", padx=16, ipady=6)
        tk.Label(dlg, text="API Key (service_role ou publishable com política):", fg="#CBD5E1", bg="#111827", font=("Segoe UI", 9, "bold")).pack(anchor="w", padx=16, pady=(12, 2))
        tk.Entry(dlg, textvariable=self.key_var, bg="#0F172A", fg="#F8FAFC", relief="flat", show="*").pack(fill="x", padx=16, ipady=6)

        def save():
            save_config(self.url_var.get(), self.key_var.get())
            dlg.destroy()
            self.refresh_list()

        tk.Button(dlg, text="Salvar e Recarregar", command=save, bg="#0284C7", fg="#FFFFFF",
                  relief="flat", pady=8, font=("Segoe UI", 9, "bold")).pack(fill="x", padx=16, pady=16)

    def open_analytics_dialog(self):
        dlg = tk.Toplevel(self.root)
        dlg.title("DL Notes — Acessos (Teste & Ativos)")
        dlg.geometry("920x520")
        dlg.configure(bg="#0B1120")

        summary_var = tk.StringVar(value="Carregando estatísticas do Supabase...")
        tk.Label(dlg, textvariable=summary_var, font=("Segoe UI", 10, "bold"), fg="#38BDF8",
                 bg="#0F172A", padx=14, pady=12, anchor="w", justify="left").pack(fill="x")

        cols = ("status", "nome", "telefone", "email", "versao", "tela", "acessos", "ultimo")
        tree = ttk.Treeview(dlg, columns=cols, show="headings")
        headers = [
            ("status", "Status", 130),
            ("nome", "Nome", 125),
            ("telefone", "Telefone", 110),
            ("email", "E-mail", 170),
            ("versao", "Versão", 65),
            ("tela", "Tela", 65),
            ("acessos", "Acessos", 65),
            ("ultimo", "Último acesso", 140),
        ]
        for key, title, width in headers:
            tree.heading(key, text=title)
            tree.column(key, width=width)
        tree.pack(fill="both", expand=True, padx=12, pady=12)

        def load_stats():
            try:
                _, resumo = supabase_request(self.url_var.get(), self.key_var.get(), "/rest/v1/dlnotes_stats_resumo?select=*")
                _, detalhes = supabase_request(self.url_var.get(), self.key_var.get(), "/rest/v1/dlnotes_aparelhos_detalhes?select=*&limit=200")
                def render():
                    if resumo:
                        r = resumo[0]
                        summary_var.set(
                            f"Total aparelhos: {r.get('total_aparelhos_unicos', 0)}   •   "
                            f"Ativos 24h: {r.get('ativos_24h', 0)}   •   "
                            f"Ativos 7d: {r.get('ativos_7d', 0)}   •   "
                            f"Ativados: {r.get('ativados', 0)}   •   "
                            f"Em teste (anônimos): {r.get('em_teste_nao_ativados', 0)}   •   "
                            f"Celulares: {r.get('celulares', 0)} / Tablets: {r.get('tablets', 0)}"
                        )
                    else:
                        summary_var.set("Nenhum acesso registrado ainda.")
                    for row in (detalhes or []):
                        ult = (row.get("ultimo_acesso") or "")[:19].replace("T", " ")
                        tree.insert("", "end", values=(
                            row.get("status", ""),
                            row.get("nome_cliente", ""),
                            row.get("telefone_cliente", ""),
                            row.get("email_licenca", ""),
                            row.get("versao", ""),
                            row.get("tipo_tela", ""),
                            row.get("acessos", 0),
                            ult,
                        ))
                dlg.after(0, render)
            except Exception as exc:
                dlg.after(0, lambda: summary_var.set(f"Erro ao carregar (execute supabase_rls_and_rpc.sql no Supabase): {exc}"))

        threading.Thread(target=load_stats, daemon=True).start()


if __name__ == "__main__":
    root = tk.Tk()
    LicenseGeneratorApp(root)
    root.mainloop()
