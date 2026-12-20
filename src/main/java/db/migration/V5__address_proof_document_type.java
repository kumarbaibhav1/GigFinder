package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Adds ADDRESS_PROOF to the allowed document types. The original CHECK constraint was declared
 * inline without a name, so its name differs between PostgreSQL and H2: look it up instead of
 * hard-coding it, then replace it with a named one.
 */
public class V5__address_proof_document_type extends BaseJavaMigration {

    private static final String TYPES = "'AADHAAR_CARD','ADDRESS_PROOF','PAN_CARD','DRIVING_LICENSE',"
            + "'SELFIE_WITH_AADHAAR','ID_CARD','PASSPORT','CERTIFICATE','RESUME','OTHER'";

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        List<String> oldChecks = new ArrayList<>();
        try (PreparedStatement find = connection.prepareStatement(
                "SELECT tc.constraint_name FROM information_schema.table_constraints tc "
                        + "JOIN information_schema.check_constraints cc "
                        + "  ON cc.constraint_name = tc.constraint_name AND cc.constraint_schema = tc.constraint_schema "
                        + "WHERE LOWER(tc.table_name) = 'documents' AND tc.constraint_type = 'CHECK' "
                        + "  AND cc.check_clause LIKE ?")) {
            find.setString(1, "%AADHAAR_CARD%");
            try (ResultSet rs = find.executeQuery()) {
                while (rs.next()) {
                    oldChecks.add(rs.getString(1));
                }
            }
        }
        try (Statement statement = connection.createStatement()) {
            for (String name : oldChecks) {
                statement.execute("ALTER TABLE documents DROP CONSTRAINT \"" + name.replace("\"", "\"\"") + "\"");
            }
            statement.execute("ALTER TABLE documents ADD CONSTRAINT ck_documents_type CHECK (type IN (" + TYPES + "))");
        }
    }
}
