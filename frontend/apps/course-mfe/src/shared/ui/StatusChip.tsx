import { Chip } from '@mui/material';
import type { SxProps, Theme } from '@mui/material';

export type StatusTone =
  | 'confirmed'
  | 'waiting'
  | 'completed'
  | 'muted'
  | 'open'
  // 옛 이름. 화면 정리(T3·T4) 전까지 호환용으로 매핑한다.
  | 'success'
  | 'warning'
  | 'primary'
  | 'neutral'
  | 'outlineSuccess';

type NewTone = 'confirmed' | 'waiting' | 'completed' | 'muted' | 'open';

const LEGACY: Record<string, NewTone> = {
  success: 'confirmed',
  warning: 'waiting',
  primary: 'completed',
  neutral: 'muted',
  outlineSuccess: 'open',
};

interface StatusChipProps {
  tone: StatusTone;
  label: string;
}

function Dot() {
  return (
    <svg aria-hidden width="8" height="8" viewBox="0 0 8 8" style={{ marginLeft: 6 }}>
      <circle cx="4" cy="4" r="4" fill="currentColor" />
    </svg>
  );
}

// UI-07: 상태 칩. 상태 값 -> tone 변환은 각 화면에서 한다.
export function StatusChip({ tone, label }: StatusChipProps) {
  const t: NewTone = LEGACY[tone] ?? (tone as NewTone);
  const sx: Record<NewTone, SxProps<Theme>> = {
    confirmed: { bgcolor: 'primary.main', color: '#fff' },
    waiting: { bgcolor: 'transparent', color: 'warning.main', border: '1px solid', borderColor: 'warning.main' },
    completed: { bgcolor: 'seal.light', color: 'seal.main', border: '1px solid', borderColor: 'seal.main' },
    muted: { bgcolor: '#ECEFEE', color: 'text.secondary' },
    open: { bgcolor: 'transparent', color: 'primary.main', border: '1px solid', borderColor: 'primary.main' },
  };
  return (
    <Chip
      size="small"
      label={label}
      icon={t === 'completed' ? <Dot /> : undefined}
      sx={{ ...sx[t], '& .MuiChip-icon': { color: 'inherit', mr: -0.25 } }}
    />
  );
}
