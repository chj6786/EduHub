import { createTheme } from '@mui/material';

// UI-07 디자인 기준표. 색·글꼴·모서리는 여기서만 정하고 화면은 theme 값을 쓴다.
// 칠판(primary) / 잉크(text) / 분필(background) / 수료 금색(seal).
declare module '@mui/material/styles' {
  interface Palette {
    seal: { main: string; light: string };
  }
  interface PaletteOptions {
    seal?: { main: string; light: string };
  }
}

const ink = '#1A2230';
const serif = '"Gowun Batang", serif';
const sans = '"Pretendard Variable", Pretendard, -apple-system, "Apple SD Gothic Neo", "Malgun Gothic", sans-serif';

export const theme = createTheme({
  palette: {
    primary: { main: '#1E4D3F', dark: '#163A2F', light: '#E3ECE8', contrastText: '#fff' },
    warning: { main: '#B45309' },
    error: { main: '#B42318' },
    seal: { main: '#B8862B', light: '#F6EEDC' },
    background: { default: '#F2F4F3', paper: '#FFFFFF' },
    text: { primary: ink, secondary: '#5B6472' },
    divider: '#D5DBD8',
  },
  typography: {
    fontFamily: sans,
    fontSize: 15,
    htmlFontSize: 16,
    h1: { fontFamily: serif, fontWeight: 700, letterSpacing: '-0.01em' },
    h2: { fontFamily: serif, fontWeight: 700, letterSpacing: '-0.01em' },
    h3: { fontFamily: serif, fontWeight: 700, letterSpacing: '-0.01em' },
    h4: { fontFamily: serif, fontWeight: 700, letterSpacing: '-0.01em', fontSize: 34, lineHeight: 1.25 },
    h5: { fontFamily: serif, fontWeight: 700, letterSpacing: '-0.01em', fontSize: 24, lineHeight: 1.3 },
    h6: { fontFamily: sans, fontWeight: 700, fontSize: 18, lineHeight: 1.4 },
    body1: { fontSize: 15, fontVariantNumeric: 'tabular-nums' },
    body2: { fontSize: 14, fontVariantNumeric: 'tabular-nums' },
    button: { textTransform: 'none', fontWeight: 600 },
  },
  shape: { borderRadius: 6 },
  components: {
    MuiCssBaseline: {
      styleOverrides: {
        body: { fontVariantNumeric: 'tabular-nums' },
        '@media (prefers-reduced-motion: reduce)': {
          '*, *::before, *::after': {
            animationDuration: '0.01ms !important',
            animationIterationCount: '1 !important',
            transitionDuration: '0.01ms !important',
            scrollBehavior: 'auto !important',
          },
        },
      },
    },
    MuiButton: { defaultProps: { disableElevation: true } },
    MuiPaper: {
      defaultProps: { elevation: 0 },
      styleOverrides: {
        root: ({ theme: t }) => ({
          border: `1px solid ${t.palette.divider}`,
          borderRadius: 12,
        }),
      },
    },
    // Dialog와 Menu(Popover)는 그림자를 유지하고 테두리는 없앤다.
    MuiDialog: { styleOverrides: { paper: { border: 'none' } } },
    MuiPopover: { styleOverrides: { paper: { border: 'none', borderRadius: 8 } } },
    MuiMenu: { styleOverrides: { paper: { border: 'none', borderRadius: 8 } } },
    MuiTableCell: {
      styleOverrides: {
        // 칸 안 줄바꿈을 막아 좁은 화면에서 글자가 세로로 쌓이지 않고 표가 가로로 스크롤되게 한다(UI-06).
        root: ({ theme: t }) => ({ borderBottom: `1px solid ${t.palette.divider}`, whiteSpace: 'nowrap' }),
        // 인쇄 표처럼 머리 아래에 잉크색 굵은 선.
        head: ({ theme: t }) => ({
          fontSize: 13,
          fontWeight: 600,
          color: t.palette.text.secondary,
          backgroundColor: 'transparent',
          borderBottom: `2px solid ${ink}`,
        }),
        body: { fontSize: 15 },
      },
    },
    MuiChip: {
      styleOverrides: { root: { fontWeight: 600, borderRadius: 4, height: 24 } },
    },
    MuiOutlinedInput: {
      styleOverrides: { root: { borderRadius: 6, backgroundColor: '#FFFFFF' } },
    },
  },
});
