package com.example.eduhub.course.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import javax.persistence.PersistenceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

/**
 * 로컬 PostgreSQL의 eduhub_test DB(test 프로필)에서 Flyway V1을 적용하고, ddl-auto=validate로 엔티티와 스키마가 일치하는지 함께
 * 확인한다. 각 테스트는 끝나면 롤백된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class CourseRepositoryTest {

  @Autowired private CourseRepository courseRepository;

  @Autowired private TestEntityManager entityManager;

  @Test
  void saveAndFindById() {
    Course saved = courseRepository.save(new Course("JPA 기초", "개발", "엔티티와 영속성 컨텍스트"));
    entityManager.flush();
    entityManager.clear();

    Course found = courseRepository.findById(saved.getId()).orElseThrow(IllegalStateException::new);

    assertThat(found.getTitle()).isEqualTo("JPA 기초");
    assertThat(found.getCategory()).isEqualTo("개발");
    assertThat(found.getDescription()).isEqualTo("엔티티와 영속성 컨텍스트");
    assertThat(found.getStatus()).isEqualTo(CourseStatus.OPEN);
  }

  /** FR-04: confirmed_count가 정원을 넘으면 CHECK 제약(ck_course_session_confirmed_count)이 막는다. */
  @Test
  void confirmedCountAboveCapacity_violatesCheckConstraint() {
    Course course = entityManager.persist(new Course("JPA 기초", "개발", "설명"));
    CourseSession session =
        entityManager.persist(new CourseSession(course, LocalDate.now().plusDays(7), "강의실 A", 2));
    entityManager.flush();

    assertThatThrownBy(
            () ->
                entityManager
                    .getEntityManager()
                    .createNativeQuery(
                        "UPDATE course_session SET confirmed_count = 3 WHERE id = ?1")
                    .setParameter(1, session.getId())
                    .executeUpdate())
        .isInstanceOf(PersistenceException.class)
        .hasStackTraceContaining("ck_course_session_confirmed_count");
  }
}
