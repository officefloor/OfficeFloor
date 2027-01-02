package net.officefloor.tutorial.statehttpserver;

/**
 * Counts the visit.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CountVisit {

	public void count(UserVisits user, TotalVisits total, RequestNotes notes) {
		notes.add("user " + user.increment());
		notes.add("total " + total.increment());
	}
}
// END SNIPPET: tutorial
