package archfixtures.bad.cycle.catalog.application;

import archfixtures.bad.cycle.vehicle.application.VehicleService;

/** VIOLATION: catalog -> vehicle closes a cycle vehicle -> catalog -> vehicle (rule 2). */
public class CatalogService {

	private VehicleService vehicles;

}
