/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.ctakes.regression.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.apache.ctakes.typesystem.type.constants.CONST;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Validates the pilot assertion-attribute gold set
 * ({@code assertion-attributes-gold-pilot.json}) as a data artifact.
 *
 * <p>This test deliberately does <b>not</b> run any pipeline and does not
 * require UMLS credentials, model files, or dictionaries. It checks the
 * invariants the gold set must keep: entity spans match the text, gold
 * values stay inside the {@link CONST} domains, every sample cites a
 * decision rule from the companion convention document, and both
 * boundary families are covered. If a sample is edited so that its
 * offsets or values drift, this test fails before the gold set is used
 * to score anything.</p>
 *
 * <p>Coverage in this pilot: the negation/uncertainty priority boundary
 * and the family-history subject displacement boundary only. The other
 * three attributes (generic, history-vs-current) are present as gold
 * fields but are not the focus of this batch; their boundary families
 * are deferred to a follow-up batch.</p>
 */
public class AssertionAttributesGoldSetTest {

	private static final String GOLD_SET_RESOURCE =
			"/org/apache/ctakes/regression/test/testdata/assertion-attributes-gold-pilot.json";

	private static final Set<String> KNOWN_RULES = new HashSet<>();
	static {
		// Rules A1-A3 and B1-B5 as defined in
		// assertion-attributes-conventions.md next to this test data.
		for (String rule : new String[]{"A1", "A2", "A3", "B1", "B2", "B3", "B4", "B5"}) {
			KNOWN_RULES.add(rule);
		}
	}

	private static final Set<String> PILOT_BOUNDARIES = new HashSet<>();
	static {
		PILOT_BOUNDARIES.add("negation_uncertainty_priority");
		PILOT_BOUNDARIES.add("subject_displacement_family");
	}

	private static final Set<String> SUBJECT_VALUES = new HashSet<>();
	static {
		SUBJECT_VALUES.add(CONST.ATTR_SUBJECT_PATIENT);
		SUBJECT_VALUES.add(CONST.ATTR_SUBJECT_FAMILY_MEMBER);
		SUBJECT_VALUES.add(CONST.ATTR_SUBJECT_DONOR_FAMILY_MEMBER);
		SUBJECT_VALUES.add(CONST.ATTR_SUBJECT_DONOR_OTHER);
		SUBJECT_VALUES.add(CONST.ATTR_SUBJECT_OTHER);
	}

	@Test
	public void testGoldSetIsWellFormed() throws IOException {
		JsonArray samples = loadSamples();

		// Pilot size: a small, hand-checkable batch, not the full 150-300.
		assertTrue("pilot gold set should hold at least 20 samples",
				samples.size() >= 20);
		assertTrue("pilot gold set should hold at most 30 samples",
				samples.size() <= 30);

		Set<String> ids = new HashSet<>();
		Set<String> boundaries = new HashSet<>();
		for (JsonElement element : samples) {
			JsonObject sample = element.getAsJsonObject();
			String id = sample.get("id").getAsString();
			assertTrue("duplicate sample id: " + id, ids.add(id));

			String boundary = sample.get("boundary").getAsString();
			assertTrue("boundary '" + boundary + "' is not a pilot boundary (sample " + id + ")",
					PILOT_BOUNDARIES.contains(boundary));
			boundaries.add(boundary);

			String ruleRef = sample.get("rule_ref").getAsString();
			assertTrue("unknown rule_ref '" + ruleRef + "' for sample " + id,
					KNOWN_RULES.contains(ruleRef));

			String text = sample.get("text").getAsString();
			String entity = sample.get("entity").getAsString();
			int start = sample.get("start").getAsInt();
			int end = sample.get("end").getAsInt();
			assertTrue("span out of range for sample " + id,
					0 <= start && start < end && end <= text.length());
			assertEquals("span does not match entity for sample " + id,
					entity, text.substring(start, end));

			// Value domains, taken directly from CONST so the gold set
			// cannot drift away from the type system.
			int negated = sample.get("negated").getAsInt();
			assertTrue("negated must be NE_POLARITY_NEGATION_PRESENT or _ABSENT (sample " + id + ")",
					negated == CONST.NE_POLARITY_NEGATION_PRESENT
							|| negated == CONST.NE_POLARITY_NEGATION_ABSENT);
			int uncertain = sample.get("uncertain").getAsInt();
			assertTrue("uncertain must be NE_UNCERTAINTY_PRESENT or _ABSENT (sample " + id + ")",
					uncertain == CONST.NE_UNCERTAINTY_PRESENT
							|| uncertain == CONST.NE_UNCERTAINTY_ABSENT);
			int history = sample.get("history").getAsInt();
			assertTrue("history must be NE_HISTORY_OF_PRESENT or _ABSENT (sample " + id + ")",
					history == CONST.NE_HISTORY_OF_PRESENT
							|| history == CONST.NE_HISTORY_OF_ABSENT);
			boolean generic = sample.get("generic").getAsBoolean();
			assertTrue("generic must be NE_GENERIC_TRUE or NE_GENERIC_FALSE (sample " + id + ")",
					generic == CONST.NE_GENERIC_TRUE || generic == CONST.NE_GENERIC_FALSE);
			assertTrue("subject must be a CONST ATTR_SUBJECT_* value (sample " + id + ")",
					SUBJECT_VALUES.contains(sample.get("subject").getAsString()));
		}

		assertEquals("pilot must cover both boundary families",
				PILOT_BOUNDARIES, boundaries);
	}

	@Test
	public void testNegationUncertaintyPrioritySamples() throws IOException {
		JsonArray samples = loadSamples();
		int count = 0;
		for (JsonElement element : samples) {
			JsonObject sample = element.getAsJsonObject();
			if (!"negation_uncertainty_priority".equals(sample.get("boundary").getAsString())) {
				continue;
			}
			count++;
			// Rule A2: "cannot rule out" / "possible" / "may have" is
			// uncertainty, NOT negation. Every such sample must carry
			// uncertain=PRESENT and negated=ABSENT.
			if ("A2".equals(sample.get("rule_ref").getAsString())) {
				assertEquals("A2 sample " + sample.get("id").getAsString() + " must be uncertain",
						CONST.NE_UNCERTAINTY_PRESENT, sample.get("uncertain").getAsInt());
				assertEquals("A2 sample " + sample.get("id").getAsString() + " must not be negated",
						CONST.NE_POLARITY_NEGATION_ABSENT, sample.get("negated").getAsInt());
			}
			// Rule A1: explicit denial / ruling out is negation, not uncertainty.
			if ("A1".equals(sample.get("rule_ref").getAsString())) {
				assertEquals("A1 sample " + sample.get("id").getAsString() + " must be negated",
						CONST.NE_POLARITY_NEGATION_PRESENT, sample.get("negated").getAsInt());
				assertEquals("A1 sample " + sample.get("id").getAsString() + " must not be uncertain",
						CONST.NE_UNCERTAINTY_ABSENT, sample.get("uncertain").getAsInt());
			}
		}
		assertTrue("need at least 10 negation/uncertainty priority samples", count >= 10);
	}

	@Test
	public void testFamilySubjectSamples() throws IOException {
		JsonArray samples = loadSamples();
		int count = 0;
		for (JsonElement element : samples) {
			JsonObject sample = element.getAsJsonObject();
			if (!"subject_displacement_family".equals(sample.get("boundary").getAsString())) {
				continue;
			}
			count++;
			String rule = sample.get("rule_ref").getAsString();
			if ("B1".equals(rule) || "B2".equals(rule) || "B4".equals(rule)) {
				// Family subject, never the patient, whatever the polarity.
				assertEquals("family-subject sample " + sample.get("id").getAsString(),
						CONST.ATTR_SUBJECT_FAMILY_MEMBER, sample.get("subject").getAsString());
			}
			if ("B3".equals(rule) || "B5".equals(rule)) {
				assertEquals("patient-subject sample " + sample.get("id").getAsString(),
						CONST.ATTR_SUBJECT_PATIENT, sample.get("subject").getAsString());
			}
		}
		assertTrue("need at least 10 family subject samples", count >= 10);
	}

	@Test
	public void testPilotDoesNotClaimOtherBoundaries() throws IOException {
		// Guardrail against scope creep: this pilot only claims the two
		// boundary families above. If a future edit adds a sample for a
		// third boundary without extending the conventions document,
		// testGoldSetIsWellFormed fails first; this test pins the intent.
		JsonArray samples = loadSamples();
		for (JsonElement element : samples) {
			JsonObject sample = element.getAsJsonObject();
			assertFalse("pilot must not add boundary '" + sample.get("boundary").getAsString()
							+ "' without a conventions update",
					!"negation_uncertainty_priority".equals(sample.get("boundary").getAsString())
							&& !"subject_displacement_family".equals(sample.get("boundary").getAsString()));
		}
	}

	private static JsonArray loadSamples() throws IOException {
		try (InputStream in = AssertionAttributesGoldSetTest.class
				.getResourceAsStream(GOLD_SET_RESOURCE)) {
			assertTrue("gold set resource not found: " + GOLD_SET_RESOURCE, in != null);
			JsonObject root = JsonParser.parseReader(
					new java.io.InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			assertEquals("unexpected gold set id", "assertion-attributes-boundary-pilot-01",
					root.get("gold_set").getAsString());
			assertEquals("unexpected gold set version", "0.1.0",
					root.get("version").getAsString());
			return root.getAsJsonArray("samples");
		}
	}
}
