import { createTheme } from '@mui/material';

// UI-06 디자인 기준표. 색·글꼴·모서리는 여기서만 정하고 화면은 theme 값을 쓴다.
const primary = '#4F46E5';

export const theme = createTheme({
  palette: {
    primary: { main: primary, dark: '#4338CA', light: '#EEF2FF' },
    success: { main: '#059669' },
    warning: { main: '#D97706' },
    background: { default: '#F6F7FB', paper: '#FFFFFF' },
    text: { primary: '#111827', secondary: '#6B7280' },
    divider: '#E5E7EB',
  },
  typography: {
    fontFamily: '"Pretendard Variable", Pretendard, -apple-system, "Apple SD Gothic Neo", "Malgun Gothic", sans-serif',
    h4: { fontSize: 28, fontWeight: 800, letterSpacing: '-0.02em' },
    h5: { fontSize: 22, fontWeight: 700 },
    h6: { fontSize: 17, fontWeight: 700 },
    overline: { fontSize: 12, fontWeight: 700, letterSpacing: '0.08em', color: primary, lineHeight: 1.5 },
    button: { textTransform: 'none', fontWeight: 700 },
  },
  shape: { borderRadius: 10 },
  components: {
    MuiButton: {
      defaultProps: { disableElevation: true },
      styleOverrides: { root: { borderRadius: 8 } },
    },
    MuiPaper: {
      defaultProps: { elevation: 0 },
      styleOverrides: {
        root: ({ theme: t }) => ({
          border: `1px solid ${t.palette.divider}`,
          borderRadius: 14,
        }),
      },
    },
    // Dialog와 Menu(Popover)는 그림자를 유지하고 테두리는 없앤다.
    MuiDialog: { styleOverrides: { paper: { border: 'none' } } },
    MuiPopover: { styleOverrides: { paper: { border: 'none', borderRadius: 10 } } },
    MuiMenu: { styleOverrides: { paper: { border: 'none', borderRadius: 10 } } },
    MuiTableCell: {
      styleOverrides: {
        // 칸 안 줄바꿈을 막아 좁은 화면에서 글자가 세로로 쌓이지 않고 표가 가로로 스크롤되게 한다(UI-06).
        root: ({ theme: t }) => ({ borderBottom: `1px solid ${t.palette.divider}`, whiteSpace: 'nowrap' }),
        head: ({ theme: t }) => ({
          fontSize: 12,
          fontWeight: 600,
          color: t.palette.text.secondary,
          backgroundColor: '#FAFAFB',
        }),
        body: { fontSize: 15 },
      },
    },
    MuiChip: {
      styleOverrides: { root: { fontWeight: 700, borderRadius: 6, height: 26 } },
    },
    MuiAppBar: {
      defaultProps: { color: 'inherit', elevation: 0 },
      styleOverrides: {
        root: ({ theme: t }) => ({
          backgroundColor: '#FFFFFF',
          color: t.palette.text.primary,
          border: 'none',
          borderRadius: 0,
          borderBottom: `1px solid ${t.palette.divider}`,
        }),
      },
    },
    MuiOutlinedInput: {
      styleOverrides: { root: { borderRadius: 8, backgroundColor: '#FFFFFF' } },
    },
  },
});
