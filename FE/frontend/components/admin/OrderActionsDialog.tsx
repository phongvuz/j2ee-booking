"use client";

import { useId, useRef, type ReactNode } from "react";
import { ToastProvider } from "@/components/admin/Toast";

export default function OrderActionsDialog({ pnr, children }: { pnr: string; children: ReactNode }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const titleId = useId();

  return <>
    <button type="button" aria-haspopup="dialog" className="cursor-pointer whitespace-nowrap font-semibold text-brand-primary hover:underline"
      onClick={() => dialog.current?.showModal()}>Vé và thao tác</button>
    <dialog ref={dialog} aria-labelledby={titleId}
      className="m-auto max-h-[90dvh] w-[calc(100%-2rem)] max-w-2xl overflow-hidden rounded-2xl bg-white text-sm text-slate-900 shadow-xl backdrop:bg-black/50">
      <ToastProvider>
        <div className="flex max-h-[90dvh] flex-col">
          <header className="flex shrink-0 items-start justify-between gap-3 border-b border-slate-200 p-4 sm:px-6">
            <h2 id={titleId} className="min-w-0 break-words text-lg font-bold">Vé và thao tác · {pnr}</h2>
            <button type="button" className="shrink-0 rounded-lg border border-slate-300 px-3 py-2 font-semibold hover:bg-slate-100"
              onClick={() => dialog.current?.close()}>Đóng</button>
          </header>
          <div className="min-h-0 space-y-4 overflow-y-auto overscroll-contain p-4 sm:p-6">{children}</div>
        </div>
      </ToastProvider>
    </dialog>
  </>;
}
