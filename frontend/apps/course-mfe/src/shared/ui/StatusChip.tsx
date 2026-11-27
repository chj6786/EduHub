import { Chip } from '@mui/material';

export type StatusTone = 'success' | 'warning' | 'primary' | 'neutral' | 'outlineSuccess';

interface StatusChipProps {
  tone: StatusTone;
  label: string;
}

// UI-06: 상태 칩. 상태 값 -> tone 변환은 각 화면에서 한다.
export function StatusChip({ tone, label }: StatusChipProps) {
  switch (tone) {
    case 'success':
      return <Chip size="small" label={label} sx={{ bgcolor: 'success.main', color: '#fff' }} />;
    case 'warning':
      return <Chip size="small" label={label} sx={{ bgcolor: 'warning.main', color: '#fff' }} />;
    case 'primary':
      return <Chip size="small" label={label} sx={{ bgcolor: 'primary.main', color: '#fff' }} />;
    case 'outlineSuccess':
      return (
        <Chip
          size="small"
          variant="outlined"
          label={label}
          sx={{ color: 'success.main', borderColor: 'success.main' }}
        />
      );
    default:
      return <Chip size="small" label={label} sx={{ bgcolor: '#E5E7EB', color: 'text.secondary' }} />;
  }
}
