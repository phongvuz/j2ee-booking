import type { ReactNode } from "react";
import ErrorScreen from "@/components/ErrorScreen";
import { springPageError } from "@/lib/spring";

export function withPageErrors<Props>(title: string, render: (props: Props) => Promise<ReactNode>) {
  return async function PageWithErrors(props: Props) {
    try {
      return await render(props);
    } catch (error) {
      return <ErrorScreen title={title} message={springPageError(error)} />;
    }
  };
}
