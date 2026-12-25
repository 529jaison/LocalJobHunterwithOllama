package com.jobpilot.scraper.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ResumeMatcherServiceTest {

    private final ResumeMatcherService matcher =
            new ResumeMatcherService(new ResumeFileLoader("C:\\JAISON'S FILES\\Resume_Updated"));

    private static final String JAISON_RESUME = """
            JAISON BABY - Senior Java Backend Developer & Technical Lead
            13 years of enterprise application experience.
            Languages: Java 17, SQL, JavaScript, HTML5, CSS3.
            Frameworks: Spring Boot 3+, Spring MVC, EJB, Struts 2, React JS.
            Platforms & Tools: OpenShift, Google Cloud (GCP), Jenkins, Maven, Git, Bitbucket, Splunk.
            Messaging & Data: Apache Kafka, Oracle Database, MySQL, Apache Cassandra.
            Architecture: Microservices, REST APIs, Event-driven architecture, CI/CD, Generative AI.
            """;

    @Test
    void seniorJavaMicroservicesRolePasses80PercentGate() {
        String jd = """
                We are hiring a Senior Java Microservices Developer with 7+ years of experience.
                Required skills: Java 17, Spring Boot, Microservices, REST APIs, Apache Kafka,
                MySQL or Oracle SQL, CI/CD with Jenkins, Maven, and Git. Cloud experience (GCP or OpenShift) is a plus.
                Responsibilities include mentoring, code reviews, and event-driven architecture.
                """;

        ResumeMatcherService.MatchEvaluation eval = matcher.evaluateMatch(
                JAISON_RESUME,
                "Senior Java Microservices Developer",
                "Java, Spring Boot, Microservices",
                jd,
                List.of("Java", "Spring Boot", "Microservices")
        );

        assertTrue(eval.score() >= 80, "Expected >= 80% match, got " + eval.score());
    }

    @Test
    void mismatchedDotNetPythonRoleFails80PercentGate() {
        String jd = """
                Looking for a Senior .NET Core / C# Engineer with 5+ years in ASP.NET, Azure,
                Entity Framework, SQL Server, and Angular.
                """;

        ResumeMatcherService.MatchEvaluation eval = matcher.evaluateMatch(
                JAISON_RESUME,
                "Senior .NET C# Developer",
                "C#, .NET",
                jd,
                List.of("Java", "Spring Boot")
        );

        assertTrue(eval.score() < 80, "Expected < 80% match for .NET role, got " + eval.score());
    }

    @Test
    void sapProjectManagementRoleScoresFarBelow80EvenWhenUserSearchedJava() {
        String sapPmJd = """
                You are a proficient project manager with a proven record of leading complex SAP programs.
                Proven track record of leading SAP S/4HANA and cloud programs (SuccessFactors, Ariba, CX).
                PMP or PRINCE2 certification; SAP Activate Project Manager certification.
                This role is open to Omani nationals only.
                """;

        ResumeMatcherService.MatchEvaluation eval = matcher.evaluateMatch(
                JAISON_RESUME,
                "Customer Facing Project Management Expert",
                "",
                sapPmJd,
                List.of("Java", "Spring Boot", "Microservices")
        );

        assertTrue(eval.score() < 40, "Expected < 40% match for non-Java SAP PM role, got " + eval.score());
    }
}
