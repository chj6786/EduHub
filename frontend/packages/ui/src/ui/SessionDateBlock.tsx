import { Box, Typography } from '@mui/material';

interface SessionDateBlockProps {
  /** YYYY-MM-DD */
  date: string;
  size?: 'md' | 'lg';
}

const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토'];
const WEEKDAY_LONG = ['일요일', '월요일', '화요일', '수요일', '목요일', '금요일', '토요일'];

// UI-07: 회차 날짜 블록. 화면에서 유일하게 대담한 요소. 날짜 계산은 UTC 기준(shared/date.ts와 동일).
export function SessionDateBlock({ date, size = 'md' }: SessionDateBlockProps) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date);
  if (!m) {
    return (
      <Typography variant="caption" color="text.secondary">
        {date}
      </Typography>
    );
  }
  const year = Number(m[1]);
  const month = Number(m[2]);
  const dayNum = Number(m[3]);
  const wd = new Date(Date.UTC(year, month - 1, dayNum)).getUTCDay();
  const lg = size === 'lg';

  return (
    <Box
      role="img"
      aria-label={`${year}년 ${month}월 ${dayNum}일 ${WEEKDAY_LONG[wd]}`}
      sx={{
        width: lg ? 80 : 64,
        flexShrink: 0,
        py: lg ? 1.25 : 1,
        borderRadius: '8px',
        bgcolor: 'primary.light',
        color: 'primary.main',
        textAlign: 'center',
        lineHeight: 1.2,
      }}
    >
      <Box aria-hidden>
        <Box sx={{ fontSize: lg ? 14 : 12 }}>{`${month}월`}</Box>
        <Box sx={{ fontFamily: '"Gowun Batang", serif', fontWeight: 700, fontSize: lg ? 44 : 32, lineHeight: 1.1 }}>
          {m[3]}
        </Box>
        <Box sx={{ fontSize: lg ? 14 : 12 }}>{WEEKDAYS[wd]}</Box>
      </Box>
    </Box>
  );
}
