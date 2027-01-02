package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #94: the Account and History pages, the invite link on the login page and the Person pickers. */
class SharedAccountPageContractTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    @Test
    void accountAndHistoryPagesAreReachableFromSidebarSecurityAndServiceWorker() throws IOException {
        assertThat(read("src/main/resources/templates/fragments/home/sidebar.html"))
                .contains("@{/account}", "#{menu.account}", "@{/history}", "#{menu.history}");
        assertThat(read("src/main/java/pt/finances/management/config/SecurityConfig.java"))
                .contains("\"/account\"", "\"/history\"", "\"/api/account/**\"", "\"/api/history/**\"");
        assertThat(read("src/main/resources/static/sw.js"))
                .contains("\"/account\"", "\"/history\"", "\"/js/account.js\"", "\"/js/history.js\"", "\"/js/people.js\"");
        assertThat(read("src/main/resources/messages.properties")).contains("menu.account=", "menu.history=", "person.label=");
        assertThat(read("src/main/resources/messages_pt.properties")).contains("menu.account=", "menu.history=", "person.label=");
    }

    @Test
    void accountPageListsMembersAndLetsTheOwnerManageInvites() throws IOException {
        assertThat(read("src/main/resources/templates/account.html")).contains(
                "@{/js/account.js(v=${appVersion})}",
                "id=\"accountMembersTableBody\"",
                "id=\"accountInvitesPanel\" hidden",
                "id=\"createInvite\"",
                "id=\"newInviteLink\"",
                "id=\"accountInvitesTableBody\""
        );
        assertThat(read("src/main/resources/static/js/account.js")).contains(
                "apiFetch(\"/api/account/members\")",
                "apiFetch(\"/api/account/invites\", {method: \"POST\"})",
                "method: \"DELETE\"",
                "/login?invite="
        );
    }

    @Test
    void historyPageFiltersByPersonAndKindOfRecord() throws IOException {
        assertThat(read("src/main/resources/templates/history.html")).contains(
                "@{/js/history.js(v=${appVersion})}",
                "id=\"historyPersonFilter\"",
                "id=\"historyTypeFilter\"",
                "id=\"historyTableBody\""
        );
        assertThat(read("src/main/resources/static/js/history.js")).contains("/api/history", "personId", "entityType");
    }

    @Test
    void theLoginPageRegistersWithTheInviteFromTheLink() throws IOException {
        assertThat(read("src/main/resources/templates/login.html")).contains("id=\"inviteNotice\"");
        assertThat(read("src/main/resources/static/js/auth-page.js")).contains("get(\"invite\")", "requestBody.inviteToken = inviteToken");
    }

    @Test
    void expensesIncomesAndDashboardHaveAPersonFilter() throws IOException {
        assertThat(read("src/main/resources/templates/expenses.html"))
                .contains("@{/js/people.js(v=${appVersion})}", "id=\"expensePersonSelect\"", "id=\"expenseFilterPersonSelect\"");
        assertThat(read("src/main/resources/templates/incomes.html"))
                .contains("@{/js/people.js(v=${appVersion})}", "id=\"profitPersonSelect\"", "id=\"profitFilterPersonSelect\"");
        assertThat(read("src/main/resources/templates/dashboard.html"))
                .contains("@{/js/people.js(v=${appVersion})}", "id=\"dashboardPersonFilter\"");
    }

    @Test
    void theDashboardHasAPerPersonBreakdownInBothLanguages() throws IOException {
        assertThat(read("src/main/resources/templates/dashboard.html"))
                .contains("id=\"personBreakdown\" hidden", "id=\"personBreakdownTableBody\"", "id=\"personBreakdownTableFoot\"");
        assertThat(read("src/main/resources/messages.properties"))
                .contains("dashboard.perPerson=", "dashboard.earned=", "dashboard.incomeShare=", "dashboard.spent=", "dashboard.leftOver=", "js.personTotal=");
        assertThat(read("src/main/resources/messages_pt.properties"))
                .contains("dashboard.perPerson=", "dashboard.earned=", "dashboard.incomeShare=", "dashboard.spent=", "dashboard.leftOver=", "js.personTotal=");
    }
}
