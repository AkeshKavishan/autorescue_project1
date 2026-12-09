package com.autorescue.db.rules;

import static com.autorescue.db.support.Refusals.Rule.CHECK;
import static com.autorescue.db.support.Refusals.Rule.UNIQUE;
import static com.autorescue.db.support.Refusals.assertRefusedBy;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.autorescue.db.support.IsolatedDatabaseTest;
import com.autorescue.db.support.TestData;

/**
 * M1 database tests 8-14 (docs/03-database.md section 9): rules on accounts, vehicles,
 * providers, provider documents and reviews.
 */
@DisplayName("Database rules: accounts, vehicles, providers and reviews (M1 tests 8-14)")
class AccountVehicleProviderRulesTest extends IsolatedDatabaseTest {

	@Test
	@DisplayName("DB-08 A provider cannot have the \"all fuel types\" compatibility row twice")
	void db08_duplicateAllFuelTypesCompatibilityIsRefused() throws SQLException {
		UUID provider = this.data.approvedProvider();
		int category = this.data.vehicleCategory();
		String insertCompatibility = """
				INSERT INTO provider_vehicle_compatibility (provider_id, category_id, fuel_type_id) VALUES (?, ?, ?)""";
		// fuel_type_id NULL means "all fuel types"; NULLS NOT DISTINCT makes two NULLs count as equal.
		this.data.execute(insertCompatibility, provider, category, null);

		assertRefusedBy(UNIQUE, "ux_provider_compat",
				() -> this.data.execute(insertCompatibility, provider, category, null));

		// A row for one specific fuel type is still allowed next to it.
		assertThat(this.data.execute(insertCompatibility, provider, category, this.data.fuelType())).isOne();
	}

	@Test
	@DisplayName("DB-09 A review rating cannot be 6")
	void db09_ratingSixIsRefused() throws SQLException {
		UUID customer = this.data.customer();
		UUID provider = this.data.approvedProvider();
		UUID request = this.data.request(customer, provider, "COMPLETED");
		String insertReview = "INSERT INTO reviews (request_id, provider_id, customer_user_id, rating) VALUES (?, ?, ?, ?)";

		assertRefusedBy(CHECK, "reviews_rating_check",
				() -> this.data.execute(insertReview, request, provider, customer, 6));

		// The highest valid rating is accepted.
		assertThat(this.data.execute(insertReview, request, provider, customer, 5)).isOne();
	}

	@Test
	@DisplayName("DB-10 The same e-mail in different letter case cannot register twice")
	void db10_sameEmailInDifferentCaseIsRefused() throws SQLException {
		this.data.userWithEmail("CUSTOMER", "Nimal.Perera@Test.AutoRescue.invalid");

		assertRefusedBy(UNIQUE, "ux_users_email",
				() -> this.data.userWithEmail("CUSTOMER", "nimal.perera@test.autorescue.INVALID"));
	}

	@Test
	@DisplayName("DB-11 An account cannot be created without confirming age 18+")
	void db11_registrationWithoutAgeConfirmationIsRefused() throws SQLException {
		assertRefusedBy(CHECK, "users_age_confirmed_check", () -> this.data.execute("""
				INSERT INTO users (role, full_name, email, phone, password_hash, age_confirmed, terms_version,
				                   terms_accepted_at)
				VALUES ('CUSTOMER', 'Test User', 'minor@test.autorescue.invalid', ?, 'not-a-real-hash', false, '1.0',
				        now())""", TestData.FAKE_PHONE));
	}

	@Test
	@DisplayName("DB-12 A verification document larger than 5 MB is refused")
	void db12_sixMegabyteDocumentIsRefused() throws SQLException {
		UUID provider = this.data.approvedProvider();
		String insertDocument = """
				INSERT INTO provider_verification_documents (provider_id, doc_type, storage_key, original_filename,
				    content_type, size_bytes)
				VALUES (?, 'BUSINESS_REGISTRATION', ?, 'registration.pdf', 'application/pdf', ?)""";

		assertRefusedBy(CHECK, "provider_verification_documents_size_bytes_check",
				() -> this.data.execute(insertDocument, provider, "documents/six-mb.pdf", 6 * 1024 * 1024));

		// Exactly 5 MB is the largest size accepted.
		assertThat(this.data.execute(insertDocument, provider, "documents/five-mb.pdf", 5 * 1024 * 1024)).isOne();
	}

	@Test
	@DisplayName("DB-12a Every permitted document type can be stored; any other type is refused")
	void db12a_everyPermittedDocumentTypeCanBeStored() throws SQLException {
		UUID provider = this.data.approvedProvider();
		String insertDocument = """
				INSERT INTO provider_verification_documents (provider_id, doc_type, storage_key, original_filename,
				    content_type, size_bytes)
				VALUES (?, ?, ?, 'document.pdf', 'application/pdf', 1024)""";

		// The API's docType values (openapi.yaml). BUSINESS_REGISTRATION is 21 characters: it only fits since V3.
		for (String type : new String[] { "BUSINESS_REGISTRATION", "NIC", "OTHER" }) {
			assertThat(this.data.execute(insertDocument, provider, type, "documents/" + type)).isOne();
		}
		assertThat(this.data.text("""
				SELECT string_agg(doc_type, ',' ORDER BY doc_type) FROM provider_verification_documents"""))
			.isEqualTo("BUSINESS_REGISTRATION,NIC,OTHER");

		// Widening the column did not loosen the rule: an unknown type is still refused.
		assertRefusedBy(CHECK, "provider_verification_documents_doc_type_check",
				() -> this.data.execute(insertDocument, provider, "PASSPORT", "documents/passport"));
	}

	@Test
	@DisplayName("DB-13 One account cannot have a second provider profile")
	void db13_secondProviderProfileForOneAccountIsRefused() throws SQLException {
		UUID owner = this.data.user("PROVIDER");
		this.data.provider(owner, "DRAFT");

		assertRefusedBy(UNIQUE, "ux_providers_owner", () -> this.data.provider(owner, "DRAFT"));
	}

	@Test
	@DisplayName("DB-14 A vehicle needs a model (from the list or typed in)")
	void db14_vehicleWithNoModelInformationIsRefused() throws SQLException {
		UUID owner = this.data.customer();
		String insertVehicle = """
				INSERT INTO vehicles (owner_user_id, category_id, fuel_type_id, brand_id, model_id, model_other,
				                      manufacture_year)
				VALUES (?, ?, ?, ?, NULL, ?, 2015)""";

		assertRefusedBy(CHECK, "ck_vehicles_model", () -> this.data.execute(insertVehicle, owner,
				this.data.vehicleCategory(), this.data.fuelType(), this.data.brand(), null));

		// A model typed in by the customer (not in the list) is enough.
		assertThat(this.data.execute(insertVehicle, owner, this.data.vehicleCategory(), this.data.fuelType(),
				this.data.brand(), "Custom build")).isOne();
	}

}
