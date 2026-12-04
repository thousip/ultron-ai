package com.ultron.app.features

import com.ultron.app.actions.Command
import com.ultron.app.actions.CommandRouter
import com.ultron.app.actions.DevWhat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WorkRouterTest {
    private fun p(s: String) = CommandRouter.parse(s)

    @Test fun projects() {
        assertEquals(Command.ProjectAdd("garden"), p("create a new project called garden"))
        assertEquals(Command.ProjectList, p("list my projects"))
        assertEquals(Command.ProjectItem("taajamandi", "note", "call the supplier on monday"), p("add a note to TaajaMandi saying call the supplier on monday"))
        assertEquals(Command.ProjectItem("ultron", "task", "fix the wake word"), p("add task fix the wake word to ULTRON project"))
        assertEquals(Command.ProjectTaskDone("ultron", "fix the wake word"), p("mark task fix the wake word as done in ULTRON"))
        assertEquals(Command.ProjectDeadline("taajamandi", "20 december"), p("set the TaajaMandi deadline to 20 December"))
        assertEquals(Command.ProjectReport("ultron"), p("how is ULTRON going"))
        assertEquals(Command.ProjectReport("taajamandi"), p("TaajaMandi project progress"))
        assertEquals(Command.ProjectReport(null), p("project report"))
    }

    @Test fun dev() {
        assertEquals(Command.DevStatus(DevWhat.BUILD), p("is the build passing?"))
        assertEquals(Command.DevStatus(DevWhat.BUILD), p("build status"))
        assertEquals(Command.DevStatus(DevWhat.COMMIT), p("what's the latest commit"))
        assertEquals(Command.DevStatus(DevWhat.ISSUES), p("open issues"))
        assertEquals(Command.DevWatchBuild, p("tell me when the build finishes"))
        assertTrue((p("explain this error: NullPointerException in MainActivity") as Command.DevAsk).text.contains("nullpointerexception"))
        assertEquals(Command.DevTask("add a settings search box"), p("claude task: add a settings search box"))
        assertTrue(p("explain this error: my api key AIzaSyA1234567890abcdefgh failed") is Command.Blocked)
        assertTrue(p("battery status") !is Command.DevStatus)
    }
}

class ProjectRulesTest {
    private val today = LocalDate.of(2026, 12, 4)

    @Test fun dates() {
        assertEquals(LocalDate.of(2026, 12, 20), ProjectRules.parseDate("20 December", today))
        assertEquals(LocalDate.of(2026, 12, 20), ProjectRules.parseDate("december 20th", today))
        assertEquals(LocalDate.of(2027, 1, 5), ProjectRules.parseDate("jan 5", today))
        assertEquals(LocalDate.of(2026, 12, 14), ProjectRules.parseDate("in 10 days", today))
        assertEquals(LocalDate.of(2026, 12, 5), ProjectRules.parseDate("tomorrow", today))
        assertNull(ProjectRules.parseDate("someday", today))
        assertNull(ProjectRules.parseDate("31 february", today))
    }

    @Test fun findAndReport() {
        val all = listOf(ProjectRules.Project("ULTRON"), ProjectRules.Project("TaajaMandi"))
        assertEquals("TaajaMandi", ProjectRules.find("taaja mandi", all)?.name)
        assertEquals("ULTRON", ProjectRules.find("ultron", all)?.name)
        assertNull(ProjectRules.find("garden", all))
        val p = ProjectRules.Project("ULTRON", notes = listOf(ProjectRules.Item("wake word test pending")),
            tasks = listOf(ProjectRules.Item("a", true), ProjectRules.Item("b"), ProjectRules.Item("c")), deadline = "2026-12-20")
        assertEquals("ULTRON: 1 of 3 tasks done (33%). Next: b, c. Deadline 20 Dec 2026, 16 days left. Latest note: wake word test pending.",
            ProjectRules.report(p, today, false))
    }
}

class DevRulesTest {
    @Test fun parsesGitHub() {
        val runs = """{"total_count":5,"workflow_runs":[{"id":1,"name":"Build ULTRON APK","display_title":"S7: files","run_number":24,"status":"completed","conclusion":"success","html_url":"https://github.com/x/y/actions/runs/1","created_at":"2026-12-04T19:00:00Z"}]}"""
        val r = DevRules.latestRun(runs)!!
        assertEquals(24, r.number); assertEquals("success", r.conclusion)
        assertEquals("Build #24 passed ✓: \"S7: files\".", DevRules.runText(r))
        val running = DevRules.latestRun(runs.replace("\"completed\"", "\"in_progress\"").replace("\"success\"", "null").replace("\"conclusion\":\"null\"", "\"conclusion\":null"))!!
        assertTrue(DevRules.runText(running).contains("in progress"))
        val issues = """[{"title":"Bug A","number":1},{"title":"PR","pull_request":{"url":"x"}},{"title":"Bug B"}]"""
        assertEquals(2 to listOf("Bug A", "Bug B"), DevRules.countIssues(issues))
        assertEquals(0, DevRules.countIssues("[]").first)
        val commit = """[{"sha":"abcdef1234567","commit":{"author":{"name":"x","date":"2026-12-04T19:00:00Z"},"message":"S7: files\n\nbody"}}]"""
        assertEquals("Latest commit abcdef1 (2026-12-04): \"S7: files\".", DevRules.latestCommit(commit))
        assertTrue(DevRules.validRepo("thousip/ultron-ai")); assertTrue(!DevRules.validRepo("../etc"))
    }
}
