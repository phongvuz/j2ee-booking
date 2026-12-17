"use client";

import { useRouter } from "next/navigation";
import { useRef, useState, type FormEvent, type ReactNode } from "react";
import { getErrorMessage, requestJson } from "@/lib/api-client";
import { useToast } from "@/components/admin/Toast";

export default function OperationForm({ operation, ids, label, children, confirm, className, buttonClass, submitDisabled, onReset }: {
  operation: string; ids?: (string | number)[]; label: string; children?: ReactNode;
  confirm?: string; className?: string; buttonClass?: string;
  submitDisabled?: boolean; onReset?: () => void;
}) {
  const router = useRouter();
  const { success } = useToast();
  const active = useRef(false);
  const [pending, setPending] = useState(false);
  const [failure, setFailure] = useState("");
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (active.current || submitDisabled || confirm && !window.confirm(confirm)) return;
    const form = event.currentTarget;
    active.current = true;
    setPending(true);
    setFailure("");
    try {
      await requestJson("/api/operations", { method: "POST",
        body: JSON.stringify({ operation, ids, fields: Object.fromEntries(new FormData(form)) }),
      });
      form.reset();
      success("Đã lưu.", label);
      router.refresh();
    } catch (error) {
      setFailure(getErrorMessage(error));
    } finally { active.current = false; setPending(false); }
  }
  return <form onSubmit={submit} onReset={onReset} noValidate className={className ?? "space-y-2"}>
    <fieldset disabled={pending} className="space-y-2">
      {children}
      <button disabled={submitDisabled} className={buttonClass ?? "rounded bg-brand-primary px-3 py-2 text-sm font-semibold text-white disabled:opacity-60"}>
        {pending ? "Đang lưu…" : label}
      </button>
    </fieldset>
    {failure && <p role="alert" className="whitespace-pre-line rounded bg-red-50 p-2 text-sm text-red-800">{failure}</p>}
  </form>;
}
