package net.officefloor.tutorial.qualifierhttpserver;

import java.util.List;

/**
 * Purchases of the shop and its archive.
 * 
 * @author Daniel Sagenschneider
 */
public record Purchases(List<String> recent, List<String> archived) {
}
