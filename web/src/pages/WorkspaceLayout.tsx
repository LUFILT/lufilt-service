import type { ComponentProps } from 'react';
import type { ApiClient } from '../shared/api/client';
import { WorkspaceShell } from '../shared/ui/WorkspaceShell';
import { useWallet } from '../features/billing/hooks';

type Props = Omit<ComponentProps<typeof WorkspaceShell>, 'creditBalance'> & { client: ApiClient; scope: number };
/** API 조회는 페이지 조합 계층에서 처리하고 공통 레이아웃에는 표시할 값만 전달한다. */
export function WorkspaceLayout({client, scope, ...props}: Props) {
    const wallet = useWallet(client, scope);
    return <WorkspaceShell {...props} creditBalance={wallet.data?.available ?? null}/>;
}
