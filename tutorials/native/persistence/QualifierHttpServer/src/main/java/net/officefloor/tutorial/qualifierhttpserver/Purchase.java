package net.officefloor.tutorial.qualifierhttpserver;

import net.officefloor.web.HttpObject;

/**
 * Purchase to add.
 * 
 * @author Daniel Sagenschneider
 */
@HttpObject
public record Purchase(int id, String product) {
}
