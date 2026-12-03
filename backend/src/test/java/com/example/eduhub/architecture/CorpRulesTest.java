package com.example.eduhub.architecture;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameEndingWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.NoSuchElementException;
import org.springframework.web.bind.annotation.RestController;

/** OPS-07: 사내 공통 규칙. 규칙을 약하게 만들지 않는다. */
@AnalyzeClasses(
    packages = "com.example.eduhub",
    importOptions = ImportOption.DoNotIncludeTests.class)
class CorpRulesTest {

  /** 계층 규칙: Controller → Service → Repository. */
  @ArchTest
  static final ArchRule controllers_do_not_use_repositories =
      noClasses()
          .that()
          .areAnnotatedWith(RestController.class)
          .should()
          .dependOnClassesThat(simpleNameEndingWith("Repository"));

  private static final DescribedPredicate<JavaConstructorCall> RAW_EXCEPTION_CONSTRUCTOR =
      new DescribedPredicate<JavaConstructorCall>(
          "raw RuntimeException/IllegalArgumentException/IllegalStateException constructor call") {
        @Override
        public boolean test(JavaConstructorCall call) {
          // 컴파일러가 만든 $deserializeLambda$는(람다 본문 lambda$...은 검사 대상이다) 우리 코드가 아니므로 제외한다.
          if ("$deserializeLambda$".equals(call.getOrigin().getName())) {
            return false;
          }
          String owner = call.getTargetOwner().getName();
          return owner.equals(RuntimeException.class.getName())
              || owner.equals(IllegalArgumentException.class.getName())
              || owner.equals(IllegalStateException.class.getName())
              || owner.equals(UnsupportedOperationException.class.getName())
              || owner.equals(NoSuchElementException.class.getName());
        }
      };

  /** 오류는 BizException(ErrorCode)로 던진다. 도메인 불변식 위반도 마찬가지다. */
  @ArchTest
  static final ArchRule no_raw_runtime_exception =
      noClasses()
          .that()
          .resideInAPackage("com.example.eduhub..")
          .should()
          .callConstructorWhere(RAW_EXCEPTION_CONSTRUCTOR);
}
