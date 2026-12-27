package gr.hua.dit.HomeSharing;

import gr.hua.dit.HomeSharing.entities.CustomUserDetails;
import gr.hua.dit.HomeSharing.entities.Home;
import gr.hua.dit.HomeSharing.entities.User;
import gr.hua.dit.HomeSharing.repositories.RentalRepository;
import gr.hua.dit.HomeSharing.repositories.UserRepository;
import gr.hua.dit.HomeSharing.services.FileStorageService;
import gr.hua.dit.HomeSharing.services.HomeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Who may see or change what. Uses the demo data: Anna, John and Alex own homes, George is a renter. */
@SpringBootTest
@AutoConfigureMockMvc
class PermissionTests {
	private static final String ANNA = "anna_home@example.com";
	private static final String JOHN = "john_home@example.com";
	private static final String GEORGE = "george@example.com";

	@MockitoBean
	private FileStorageService fileStorageService;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private RentalRepository rentalRepository;

	@Autowired
	private HomeService homeService;

	private int idOf(String email) {
		return userRepository.findByEmail(email).orElseThrow().getId();
	}

	private RequestPostProcessor as(String email, String role) {
		return user(new CustomUserDetails(idOf(email), email, "x", List.of(new SimpleGrantedAuthority(role))));
	}

	private RequestPostProcessor owner(String email) {
		return as(email, "ROLE_HOMEOWNER");
	}

	private RequestPostProcessor renter() {
		return as(GEORGE, "ROLE_RENTER");
	}

	private RequestPostProcessor admin() {
		return as("first-admin@example.com", "ROLE_ADMIN");
	}

	private Home homeOf(String email) {
		return homeService.getAcceptedHomes().stream()
				.filter(home -> home.getHomeOwner().getEmail().equals(email)).findFirst().orElseThrow();
	}

	/** Every field that the form for a home really has. */
	private MockHttpServletRequestBuilder homeForm(String url, String address) {
		return post(url).with(csrf())
				.param("dailyPrice", "10")
				.param("characteristics.address", address)
				.param("characteristics.area", "Athens")
				.param("characteristics.rooms", "2")
				.param("characteristics.bathrooms", "1")
				.param("characteristics.squareMeters", "60")
				.param("characteristics.floor", "1")
				.param("characteristics.humanCapacity", "3");
	}

	private Home findByAddress(List<Home> homes, String address) {
		return homes.stream().filter(home -> home.getCharacteristics().getAddress().equals(address)).findFirst().orElse(null);
	}

	// ── homes ──────────────────────────────────────────────────────────

	@Test
	void ownerCanAddAHomeThatWaitsForApproval() throws Exception {
		mockMvc.perform(homeForm("/home", "Normal 1").with(owner(JOHN))).andExpect(status().is3xxRedirection());
		Home added = findByAddress(homeService.getPendingHomes(), "Normal 1");
		assertNotNull(added);
		assertEquals(idOf(JOHN), added.getHomeOwner().getId());
	}

	@Test
	void ownerCannotApproveTheirOwnHome() throws Exception {
		mockMvc.perform(homeForm("/home", "Self approved 1").with(owner(JOHN)).param("accepted", "true"));
		assertNull(findByAddress(homeService.getAcceptedHomes(), "Self approved 1"));
		assertNotNull(findByAddress(homeService.getPendingHomes(), "Self approved 1"));
	}

	@Test
	void ownerCannotTakeOverAnotherHome() throws Exception {
		Home before = homeOf(ANNA);
		mockMvc.perform(homeForm("/home", "Taken 1").with(owner(JOHN)).param("id", String.valueOf(before.getId())));
		Home after = homeService.getHome(before.getId());
		assertEquals(ANNA, after.getHomeOwner().getEmail());
		assertEquals(before.getDailyPrice(), after.getDailyPrice());
	}

	@Test
	void ownerCannotOverwriteTheDescriptionOfAnotherHome() throws Exception {
		Home before = homeOf(ANNA);
		mockMvc.perform(homeForm("/home", "Overwritten 1").with(owner(JOHN))
				.param("characteristics.id", String.valueOf(before.getCharacteristics().getId())));
		assertEquals(before.getCharacteristics().getAddress(),
				homeService.getHome(before.getId()).getCharacteristics().getAddress());
	}

	@Test
	void ownerCanEditOnlyTheirOwnHome() throws Exception {
		Home annas = homeOf(ANNA);
		String id = String.valueOf(annas.getId());
		mockMvc.perform(homeForm("/home/edit", "Edited 1").with(owner(JOHN)).param("id", id));
		assertEquals(annas.getDailyPrice(), homeService.getHome(annas.getId()).getDailyPrice());

		Home johns = homeOf(JOHN);
		mockMvc.perform(homeForm("/home/edit", johns.getCharacteristics().getAddress()).with(owner(JOHN))
				.param("id", String.valueOf(johns.getId()))).andExpect(redirectedUrl("/home/ownedhomes"));
		assertEquals(10, homeService.getHome(johns.getId()).getDailyPrice());
	}

	@Test
	void ownerCannotDeleteAnotherHome() throws Exception {
		int id = homeOf(ANNA).getId();
		mockMvc.perform(delete("/home/" + id).with(csrf()).with(owner(JOHN)));
		assertNotNull(homeService.getHome(id));
	}

	@Test
	void onlyTheAdministratorApprovesHomes() throws Exception {
		mockMvc.perform(homeForm("/home", "Waiting 1").with(owner(JOHN)));
		int id = findByAddress(homeService.getPendingHomes(), "Waiting 1").getId();
		mockMvc.perform(patch("/home/accept/" + id).with(csrf()).with(owner(JOHN))).andExpect(status().isForbidden());
		mockMvc.perform(patch("/home/accept/" + id).with(csrf()).with(renter())).andExpect(status().isForbidden());
		mockMvc.perform(patch("/home/accept/" + id).with(csrf()).with(admin())).andExpect(status().is3xxRedirection());
		assertTrue(homeService.getHome(id).getAccepted());
	}

	@Test
	void homesThatAreNotApprovedAreHiddenFromOthers() throws Exception {
		mockMvc.perform(homeForm("/home", "Hidden 1").with(owner(JOHN)));
		String url = "/home/" + findByAddress(homeService.getPendingHomes(), "Hidden 1").getId();
		mockMvc.perform(get(url)).andExpect(redirectedUrl("/home"));
		mockMvc.perform(get(url).with(renter())).andExpect(redirectedUrl("/home"));
		mockMvc.perform(get(url).with(owner(ANNA))).andExpect(redirectedUrl("/home"));
		mockMvc.perform(get(url).with(owner(JOHN))).andExpect(status().isOk());
		mockMvc.perform(get(url).with(admin())).andExpect(status().isOk());
	}

	@ParameterizedTest
	@ValueSource(strings = {"/home/pending", "/home/declined"})
	void onlyTheAdministratorSeesTheListsOfAllRequests(String url) throws Exception {
		mockMvc.perform(get(url).with(owner(ANNA))).andExpect(status().isForbidden());
		mockMvc.perform(get(url).with(admin())).andExpect(status().isOk());
	}

	@ParameterizedTest
	@ValueSource(strings = {"dailyPrice", "characteristics.humanCapacity", "characteristics.squareMeters", "characteristics.address"})
	void homeWithAMissingValueShowsTheFormAgain(String field) throws Exception {
		mockMvc.perform(homeForm("/home", "Incomplete 1").with(owner(JOHN)).with(request -> {
			request.removeParameter(field);
			return request;
		})).andExpect(status().isOk()).andExpect(view().name("home/home_form"));
		assertNull(findByAddress(homeService.getHomes(), "Incomplete 1"));
	}

	// ── bookings ───────────────────────────────────────────────────────

	@Test
	void onlyTheOwnerAndTheAdministratorSeeWhoBookedAHome() throws Exception {
		String url = "/home/" + homeOf(ANNA).getId() + "/rentals";
		mockMvc.perform(get(url).with(renter())).andExpect(content().string(not(containsString("Anna Mi"))));
		mockMvc.perform(get(url).with(owner(JOHN))).andExpect(content().string(not(containsString("Anna Mi"))));
		mockMvc.perform(get(url).with(owner(ANNA))).andExpect(content().string(containsString("Anna Mi")));
		mockMvc.perform(get(url).with(admin())).andExpect(content().string(containsString("Anna Mi")));
	}

	@ParameterizedTest
	@CsvSource({"'',2030-05-03,2", "2030-05-01,'',2", "2030-05-01,2030-05-03,''", "2030-05-01,2030-05-03,0",
			"2030-05-01,2030-05-03,-3", "not a date,2030-05-03,2", "2030-05-01,2030-05-03,many", "'','',''"})
	void bookingWithMissingOrWrongValuesShowsTheFormAgain(String start, String end, String people) throws Exception {
		long before = rentalRepository.count();
		mockMvc.perform(post("/home/" + homeOf(ANNA).getId() + "/rent").with(csrf()).with(renter())
						.param("startDate", start).param("endDate", end).param("numberOfPeople", people))
				.andExpect(status().isOk()).andExpect(view().name("home/home_details"));
		assertEquals(before, rentalRepository.count());
	}

	@Test
	void bookingAHomeThatDoesNotExistGoesBackToTheList() throws Exception {
		mockMvc.perform(post("/home/999999/rent").with(csrf()).with(renter())
				.param("startDate", "2030-05-01").param("endDate", "2030-05-03").param("numberOfPeople", "1"))
				.andExpect(redirectedUrl("/home"));
	}

	@Test
	void bookingCannotSetItsPriceOrApproval() throws Exception {
		Home home = homeOf("alex_home@example.com");
		LocalDate start = LocalDate.now().plusYears(2);
		mockMvc.perform(post("/home/" + home.getId() + "/rent").with(csrf()).with(renter())
				.param("startDate", start.toString()).param("endDate", start.plusDays(1).toString())
				.param("numberOfPeople", "1").param("totalPrice", "0").param("accepted", "true"));
		var booking = rentalRepository.findByRenterId(idOf(GEORGE)).stream()
				.filter(rental -> rental.getStartDate().equals(start)).findFirst().orElseThrow();
		assertNull(booking.getAccepted());
		assertEquals(2 * home.getDailyPrice(), booking.getTotalPrice());

		// Only the owner of that home may answer it
		mockMvc.perform(patch("/rental/accept/" + booking.getId()).with(csrf()).with(owner(JOHN)));
		assertNull(rentalRepository.findById(booking.getId()).orElseThrow().getAccepted());
		mockMvc.perform(patch("/rental/accept/" + booking.getId()).with(csrf()).with(owner("alex_home@example.com")));
		assertTrue(rentalRepository.findById(booking.getId()).orElseThrow().getAccepted());
	}

	// ── users ──────────────────────────────────────────────────────────

	@Test
	void registrationCannotBringAnApprovedHome() throws Exception {
		mockMvc.perform(userForm("/register-owner", "sneaky@example.com")
				.param("address", "Street").param("area", "Athens")
				.param("ownedHomes[0].accepted", "true").param("ownedHomes[0].dailyPrice", "1")
				.param("ownedHomes[0].characteristics.address", "Smuggled 1").param("ownedHomes[0].characteristics.area", "Athens")
				.param("ownedHomes[0].characteristics.floor", "1").param("ownedHomes[0].characteristics.rooms", "1")
				.param("ownedHomes[0].homeOwner.firstName", "Extra").param("ownedHomes[0].homeOwner.lastName", "User")
				.param("ownedHomes[0].homeOwner.email", "extra@example.com").param("ownedHomes[0].homeOwner.password", "secret")
				.param("ownedHomes[0].homeOwner.phoneNumber", "0987654321").param("ownedHomes[0].homeOwner.birthDate", "1995-05-20")
				.param("ownedHomes[0].homeOwner.address", "Street").param("ownedHomes[0].homeOwner.area", "Athens"));
		assertNull(findByAddress(homeService.getHomes(), "Smuggled 1"));
		assertTrue(userRepository.findByEmail("extra@example.com").isEmpty());
		assertTrue(userRepository.findByEmail("sneaky@example.com").isPresent());
	}

	@ParameterizedTest
	@ValueSource(strings = {"/users", "/users/renters", "/users/owners", "/rental"})
	void onlyTheAdministratorSeesUsersAndAllBookings(String url) throws Exception {
		mockMvc.perform(get(url).with(renter())).andExpect(status().isForbidden());
		mockMvc.perform(get(url).with(owner(ANNA))).andExpect(status().isForbidden());
		mockMvc.perform(get(url).with(admin())).andExpect(status().isOk());
	}

	@Test
	void onlyTheAdministratorChangesUsers() throws Exception {
		User george = userRepository.findByEmail(GEORGE).orElseThrow();
		for (String url : List.of("/renter/edit", "/homeowner/edit")) {
			mockMvc.perform(userForm(url, "changed@example.com").param("id", String.valueOf(george.getId())).with(owner(ANNA)))
					.andExpect(status().isForbidden());
		}
		mockMvc.perform(delete("/user/" + george.getId()).with(csrf()).with(owner(ANNA))).andExpect(status().isForbidden());
		mockMvc.perform(delete("/renter/" + george.getId()).with(csrf()).with(owner(ANNA))).andExpect(status().isForbidden());
		assertTrue(userRepository.findByEmail(GEORGE).isPresent());
	}

	@Test
	void administratorCanEditUsers() throws Exception {
		for (String[] change : new String[][]{{"alex@example.com", "/renter/edit"}, {"alex_home@example.com", "/homeowner/edit"}}) {
			String password = userRepository.findByEmail(change[0]).orElseThrow().getPassword();
			mockMvc.perform(userForm(change[1], change[0]).param("id", String.valueOf(idOf(change[0]))).with(admin())
							.param("address", "Street").param("area", "Patra")
							.with(request -> { // this form has no password field
								request.removeParameter("password");
								return request;
							}))
					.andExpect(redirectedUrl("/users"));
			User changed = userRepository.findByEmail(change[0]).orElseThrow();
			assertEquals("Jane", changed.getFirstName());
			assertEquals(password, changed.getPassword());
		}
	}

	private MockHttpServletRequestBuilder userForm(String url, String email) {
		return post(url).with(csrf()).param("firstName", "Jane").param("lastName", "Doe").param("email", email)
				.param("password", "secret").param("phoneNumber", "0987654321").param("birthDate", "1995-05-20");
	}
}
