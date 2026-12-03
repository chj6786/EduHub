import {
  Alert,
  Box,
  Button,
  CircularProgress,
  FormControl,
  InputLabel,
  MenuItem,
  Paper,
  Select,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TablePagination,
  TableRow,
  TextField,
} from '@mui/material';
import { type FormEvent, useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { CATEGORIES } from '../constants/categories';
import { STATUS_LABELS } from '../constants/status';
import { useCourses } from '../hooks/useCourses';
import { EmptyState } from '../shared/ui/EmptyState';
import { PageHeader } from '../shared/ui/PageHeader';
import { StatusChip } from '../shared/ui/StatusChip';

const PAGE_SIZE_OPTIONS = [10, 20, 50];

export interface CourseListPageProps {
  /** 행을 고르면 과정 id를 넘긴다 (FR-02 상세로 이동). */
  onSelectCourse?: (courseId: number) => void;
}

/** 과정 목록 화면 (FR-01). 데이터는 useCourses로만 가져온다. */
export default function CourseListPage({ onSelectCourse }: CourseListPageProps = {}) {
  // 검색어·분류·페이지는 URL 쿼리에 둬서 뒤로가기·새로고침에도 유지한다 (D-31).
  const [searchParams, setSearchParams] = useSearchParams();
  const keyword = searchParams.get('keyword') ?? '';
  const category = searchParams.get('category') ?? '';
  const pageParam = Number(searchParams.get('page'));
  const page = Number.isInteger(pageParam) && pageParam > 0 ? pageParam : 0;
  const sizeParam = Number(searchParams.get('size'));
  const size = PAGE_SIZE_OPTIONS.includes(sizeParam) ? sizeParam : 20;
  const [keywordInput, setKeywordInput] = useState(keyword);
  // 뒤로가기 등으로 URL의 검색어가 바뀌면 입력칸도 따라간다.
  useEffect(() => setKeywordInput(keyword), [keyword]);

  const updateParams = (next: { keyword?: string; category?: string; page?: number; size?: number }) => {
    const merged = { keyword, category, page, size, ...next };
    const params = new URLSearchParams();
    if (merged.keyword) params.set('keyword', merged.keyword);
    if (merged.category) params.set('category', merged.category);
    if (merged.page > 0) params.set('page', String(merged.page));
    if (merged.size !== 20) params.set('size', String(merged.size));
    // 같은 조건이면 이력을 쌓지 않는다.
    if (params.toString() === searchParams.toString()) return;
    setSearchParams(params);
  };

  const { data, loading, error } = useCourses({ keyword, category, page, size });
  const courses = data?.content ?? [];

  // 검색 조건이 바뀌면 첫 페이지부터 다시 본다.
  const handleSearch = (event: FormEvent) => {
    event.preventDefault();
    updateParams({ keyword: keywordInput.trim(), page: 0 });
  };

  const handleCategoryChange = (value: string) => {
    updateParams({ category: value, page: 0 });
  };

  return (
    <>
      <PageHeader title="교육과정" description="분류와 과정명으로 찾고, 회차를 골라 신청합니다." />

      <Stack
        component="form"
        direction={{ xs: 'column', sm: 'row' }}
        spacing={2}
        onSubmit={handleSearch}
        sx={{ mb: 3 }}
      >
        <TextField
          label="과정명"
          size="small"
          value={keywordInput}
          onChange={(e) => setKeywordInput(e.target.value)}
          sx={{ flex: 1 }}
        />
        <FormControl size="small" sx={{ minWidth: 140 }}>
          <InputLabel id="category-label">분류</InputLabel>
          <Select
            labelId="category-label"
            label="분류"
            value={category}
            onChange={(e) => handleCategoryChange(e.target.value)}
          >
            <MenuItem value="">전체</MenuItem>
            {CATEGORIES.map((c) => (
              <MenuItem key={c} value={c}>
                {c}
              </MenuItem>
            ))}
          </Select>
        </FormControl>
        <Button type="submit" variant="contained">
          검색
        </Button>
      </Stack>

      {error && (
        <Alert severity="error" sx={{ mb: 2 }}>
          과정 목록을 불러오지 못했습니다. ({error.message})
        </Alert>
      )}

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress aria-label="불러오는 중" />
        </Box>
      ) : (
        !error && (
          <>
            {courses.length === 0 ? (
              <EmptyState title="조건에 맞는 교육과정이 없습니다" description="검색어를 줄이거나 분류를 바꿔 보세요." />
            ) : (
              <TableContainer component={Paper}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>과정명</TableCell>
                      <TableCell width={120}>분류</TableCell>
                      <TableCell width={100}>상태</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {courses.map((course) => (
                      <TableRow
                        key={course.id}
                        hover
                        tabIndex={onSelectCourse ? 0 : undefined}
                        sx={{
                          '&:last-child td': { borderBottom: 0 },
                          ...(onSelectCourse ? { cursor: 'pointer' } : {}),
                        }}
                        onClick={() => course.id != null && onSelectCourse?.(course.id)}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter' && course.id != null) onSelectCourse?.(course.id);
                        }}
                      >
                        <TableCell sx={{ color: 'text.primary', fontWeight: 600 }}>{course.title}</TableCell>
                        <TableCell sx={{ color: 'text.secondary' }}>{course.category}</TableCell>
                        <TableCell>
                          <StatusChip
                            tone={course.status === 'OPEN' ? 'open' : 'muted'}
                            label={STATUS_LABELS[course.status ?? ''] ?? course.status ?? ''}
                          />
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            )}
            <TablePagination
              component="div"
              count={data?.totalElements ?? 0}
              page={page}
              rowsPerPage={size}
              rowsPerPageOptions={PAGE_SIZE_OPTIONS}
              onPageChange={(_, newPage) => updateParams({ page: newPage })}
              onRowsPerPageChange={(e) => {
                updateParams({ size: Number(e.target.value), page: 0 });
              }}
              labelRowsPerPage="페이지당"
            />
          </>
        )
      )}
    </>
  );
}
