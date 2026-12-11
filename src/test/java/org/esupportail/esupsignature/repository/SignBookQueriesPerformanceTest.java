package org.esupportail.esupsignature.repository;

import jakarta.persistence.Entity;
import org.esupportail.esupsignature.entity.User;
import org.flywaydb.core.Flyway;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.hibernate.SpringImplicitNamingStrategy;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs only against an explicitly supplied disposable PostgreSQL database. */
@EnabledIfSystemProperty(named = "signbooks.test.jdbc-url", matches = "jdbc:postgresql:.*")
class SignBookQueriesPerformanceTest {

    private static String jdbcUrl;
    private static String schema;
    private static SessionFactory sessionFactory;

    @BeforeAll
    static void initialize() throws Exception {
        jdbcUrl = System.getProperty("signbooks.test.jdbc-url");
        schema = "signbooks_test_" + UUID.randomUUID().toString().replace("-", "");
        Flyway.configure().dataSource(jdbcUrl, null, null).schemas(schema).defaultSchema(schema).load().migrate();
        Configuration configuration = new Configuration();
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        for (org.springframework.beans.factory.config.BeanDefinition beanDefinition : scanner.findCandidateComponents("org.esupportail.esupsignature.entity")) {
            configuration.addAnnotatedClass(Class.forName(beanDefinition.getBeanClassName()));
        }
        configuration.setImplicitNamingStrategy(new SpringImplicitNamingStrategy());
        configuration.setPhysicalNamingStrategy(new CamelCaseToUnderscoresNamingStrategy());
        configuration.setProperty("hibernate.connection.url", jdbcUrl);
        configuration.setProperty("hibernate.default_schema", schema);
        configuration.setProperty("hibernate.hbm2ddl.auto", "none");
        configuration.setProperty("hibernate.show_sql", "false");
        sessionFactory = configuration.buildSessionFactory();
    }

    @AfterAll
    static void cleanup() throws Exception {
        if (sessionFactory != null) {
            sessionFactory.close();
        }
        if (schema != null) {
            try (Connection connection = DriverManager.getConnection(jdbcUrl); Statement statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            }
        }
    }

    @Test
    void preservesResultsForEmptyHiddenDeletedAndMultipleRecipientBooks() throws Exception {
        seed(40, 3);
        try (Connection connection = DriverManager.getConnection(jdbcUrl); Statement statement = connection.createStatement()) {
            connection.setSchema(schema);
            statement.execute("UPDATE sign_book SET workflow_name=NULL WHERE id=1");
            statement.execute("UPDATE sign_book SET create_by_id=NULL WHERE id=3");
            statement.execute("INSERT INTO live_workflow_step(id,sign_type) VALUES (41,'signature'),(42,'signature')");
            statement.execute("INSERT INTO live_workflow(id,current_step_id) VALUES (41,41),(42,42)");
            statement.execute("INSERT INTO sign_book(id,create_by_id,live_workflow_id) VALUES (41,1,NULL),(42,1,41),(43,1,42)");
            statement.execute("INSERT INTO recipient(id,user_id) VALUES (81,2),(82,2)");
            statement.execute("INSERT INTO live_workflow_step_recipients VALUES (42,81),(42,82)");
        }
        compareQueries("boundaries");
        try (Session session = sessionFactory.openSession()) {
            User user = session.getReference(User.class, 1L);
            // Four assigned empty books and one created book; missing steps/recipients stay excluded.
            assertThat(execute(session, query("countEmpty", 1), Map.of("user", user))).isEqualTo(List.of(5L));
        }
    }

    @Test
    void measuresLargeHistoryAndLargeDocumentBundles() throws Exception {
        seed(100_000, 10);
        compareQueries("100000 books / 10 documents");
        seed(2_000, 500);
        compareQueries("2000 books / 500 documents");
    }

    @Test
    void preservesWorkflowFiltersAcrossPostgresPlanModes() throws Exception {
        seed(20_000, 10);
        compareWorkflowPlanModes("20000 books / 10 documents");
        seed(2_000, 500);
        compareWorkflowPlanModes("2000 books / 500 documents");
        seed(10_000, 1);
        compareWorkflowPlanModes("10000 books / 1 document");
    }

    private void compareWorkflowPlanModes(String scenario) throws Exception {
        for (String mode : List.of("auto", "force_custom_plan", "force_generic_plan")) {
            try (Session session = sessionFactory.openSession()) {
                Transaction transaction = session.beginTransaction();
                try {
                    session.doWork(connection -> {
                        try (Statement statement = connection.createStatement()) {
                            statement.execute("SET LOCAL plan_cache_mode = " + mode);
                        }
                    });
                    for (long userId : List.of(1L, 2L, 1000L)) {
                        User user = session.getReference(User.class, userId);
                        compare(session, scenario + " / " + mode, "findAllWorkflowNames", 1, Map.of("user", user));
                    }
                } finally {
                    transaction.rollback();
                }
            }
        }
    }

    private void compareQueries(String scenario) throws Exception {
        try (Session session = sessionFactory.openSession()) {
            for (long userId : List.of(1L, 2L, 1000L)) {
                User user = session.getReference(User.class, userId);
                for (String name : List.of("countEmpty", "countToSign", "countByCreateByEppnAndDeleted", "findAllWorkflowNames")) {
                    compare(session, scenario, name, 1, Map.of("user", user));
                }
                Map<String, Object> parameters = new java.util.HashMap<>();
                parameters.put("user", user);
                parameters.put("workflowFilter", null);
                parameters.put("docTitleFilter", null);
                parameters.put("creatorFilter", null);
                measureFilter(session, scenario, "findUserByRecipientAndCreateBy", 4, parameters);
                parameters.put("workflowFilter", "Circuit 1");
                parameters.put("docTitleFilter", "%document 1%");
                parameters.put("creatorFilter", session.getReference(User.class, 3L));
                measureFilter(session, scenario, "findUserByRecipientAndCreateBy", 4, parameters);
            }
        }
    }

    private void compare(Session session, String scenario, String name, int argumentCount, Map<String, Object> parameters) throws Exception {
        String optimized = query(name, argumentCount);
        String legacy = legacyQuery(name);
        List<?> expected = execute(session, legacy, parameters);
        List<?> actual = execute(session, optimized, parameters);
        assertThat(normalize(actual)).as("%s / %s / %s", scenario, name, parameters)
                .containsExactlyInAnyOrderElementsOf(normalize(expected));
        // Both variants are warmed up; alternate their order to limit cache bias.
        long legacyNanos = 0;
        long optimizedNanos = 0;
        for (int iteration = 0; iteration < 3; iteration++) {
            if (iteration % 2 == 0) {
                legacyNanos += measure(session, legacy, parameters);
                optimizedNanos += measure(session, optimized, parameters);
            } else {
                optimizedNanos += measure(session, optimized, parameters);
                legacyNanos += measure(session, legacy, parameters);
            }
        }
        User user = (User) parameters.get("user");
        System.out.printf("SIGNBOOKS %s | user=%d | %s | filtered=%s | before=%.2f ms | after=%.2f ms%n",
                scenario, user.getId(), name, parameters.get("workflowFilter") != null,
                legacyNanos / 3_000_000.0, optimizedNanos / 3_000_000.0);
    }

    private void measureFilter(Session session, String scenario, String name, int argumentCount, Map<String, Object> parameters) throws Exception {
        String hql = query(name, argumentCount);
        execute(session, hql, parameters);
        long nanos = 0;
        for (int iteration = 0; iteration < 3; iteration++) {
            nanos += measure(session, hql, parameters);
        }
        User user = (User) parameters.get("user");
        System.out.printf("SIGNBOOKS %s | user=%d | %s | filtered=%s | unchanged=%.2f ms%n",
                scenario, user.getId(), name, parameters.get("workflowFilter") != null, nanos / 3_000_000.0);
    }

    private long measure(Session session, String hql, Map<String, Object> parameters) {
        long start = System.nanoTime();
        execute(session, hql, parameters);
        return System.nanoTime() - start;
    }

    private List<?> execute(Session session, String hql, Map<String, Object> parameters) {
        org.hibernate.query.Query<?> query = session.createQuery(hql);
        parameters.forEach(query::setParameter);
        query.setTimeout(30);
        return query.getResultList();
    }

    private List<List<?>> normalize(List<?> values) {
        List<List<?>> normalized = new ArrayList<>();
        for (Object value : values) {
            if (value instanceof Object[] tuple) {
                normalized.add(Arrays.asList(tuple));
            } else {
                normalized.add(Collections.singletonList(value));
            }
        }
        return normalized;
    }

    private String query(String name, int argumentCount) throws Exception {
        for (Method method : SignBookRepository.class.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == argumentCount) {
                return method.getAnnotation(Query.class).value();
            }
        }
        throw new NoSuchMethodException(name);
    }

    private void seed(int books, int documentsPerBook) throws Exception {
        try (Connection connection = DriverManager.getConnection(jdbcUrl); Statement statement = connection.createStatement()) {
            connection.setSchema(schema);
            statement.execute("TRUNCATE action, user_account, live_workflow_step, live_workflow, recipient, sign_book, sign_request CASCADE");
            statement.execute("INSERT INTO user_account(id,eppn,email,name,firstname) SELECT n,'user'||n,'user'||n||'@example.org','Name '||n,'Firstname '||n FROM generate_series(1,1000)n");
            statement.execute("INSERT INTO live_workflow_step(id,sign_type) SELECT n,'signature' FROM generate_series(1," + books + ")n");
            statement.execute("INSERT INTO live_workflow(id,current_step_id) SELECT n,n FROM generate_series(1," + books + ")n");
            statement.execute("INSERT INTO recipient(id,user_id) SELECT n,CASE WHEN ((n-1)/2+1)%10=0 THEN 1 ELSE 2 END FROM generate_series(1," + books * 2 + ")n");
            statement.execute("INSERT INTO live_workflow_step_recipients SELECT (n-1)/2+1,n FROM generate_series(1," + books * 2 + ")n");
            statement.execute("INSERT INTO sign_book(id,create_by_id,status,deleted,workflow_name,subject,live_workflow_id) SELECT n,2+n%999,CASE WHEN n%7=0 THEN 'deleted' ELSE 'pending' END,CASE WHEN n%13=0 THEN true WHEN n%3=0 THEN NULL ELSE false END,'Circuit '||n%100,'Document '||n,n FROM generate_series(1," + books + ")n");
            statement.execute("INSERT INTO sign_book_team SELECT n,2 FROM generate_series(1," + books + ")n");
            statement.execute("INSERT INTO sign_book_team SELECT n,1 FROM generate_series(1,LEAST(100," + books + "))n");
            statement.execute("INSERT INTO sign_book_hided_by SELECT n,1 FROM generate_series(11," + books + ",11)n");
            statement.execute("INSERT INTO sign_request(id,parent_sign_book_id,status) SELECT (sb.id-1)*" + documentsPerBook + "+d,sb.id,'pending' FROM sign_book sb CROSS JOIN generate_series(1," + documentsPerBook + ")d WHERE sb.id%10<>0");
            statement.execute("INSERT INTO sign_book_sign_requests SELECT parent_sign_book_id,id,((id-1)%" + documentsPerBook + ")::integer FROM sign_request");
            statement.execute("INSERT INTO action(id,action_type) SELECT id,'none' FROM recipient");
            statement.execute("INSERT INTO sign_request_recipient_has_signed SELECT sr.id,sr.parent_sign_book_id*2,sr.parent_sign_book_id*2 FROM sign_request sr WHERE (sr.id-1)%" + documentsPerBook + "=0");
            statement.execute("ANALYZE");
        }
    }

    private String legacyQuery(String name) {
        if (name.equals("countEmpty")) {
            return """
                    select count(distinct sb) from SignBook sb join sb.liveWorkflow.currentStep.recipients r where size(sb.signRequests) = 0 and (r.user = :user or sb.createBy = :user)
                    """;
        }
        if (name.equals("countToSign")) {
            return """
                    select count(sb) from SignBook sb
                    where sb.status = 'pending'
                    and size(sb.signRequests) > 0
                    and (sb.deleted is null or sb.deleted != true)
                    and :user not member of sb.hidedBy
                    and exists (
                    select 1 from SignRequest sr
                    join sr.recipientHasSigned rhs
                    where sr.parentSignBook = sb
                    and key(rhs).user = :user
                    and rhs.actionType = 'none'
                    )
                    and exists (
                    select 1 from LiveWorkflowStep lws
                    join lws.recipients r
                    where lws = sb.liveWorkflow.currentStep
                    and r.user = :user
                    )
                    """;
        }

        if (name.equals("countByCreateByEppnAndDeleted")) {
            return """
                    select count(sb) from SignBook sb
                    where sb.createBy = :user
                    and :user not member of sb.hidedBy
                    and size(sb.signRequests) > 0
                    and (sb.deleted = true or sb.status = 'deleted')
                    """;
        }

        if (name.equals("findAllWorkflowNames")) {
            return """
                    select distinct sb.workflowName from SignBook sb
                    left join sb.team team
                    where (team = :user)
                    and :user not member of sb.hidedBy
                    and size(sb.signRequests) > 0
                    and sb.status <> 'deleted' and (sb.deleted is null or sb.deleted != true)
                    """;
        }
        throw new IllegalArgumentException(name);
    }
}
