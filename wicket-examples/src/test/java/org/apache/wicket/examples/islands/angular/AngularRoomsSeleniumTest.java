/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.wicket.examples.islands.angular;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.wicket.examples.AjaxEngineSelector.Engine;
import org.apache.wicket.examples.islands.IslandSeleniumTestCase;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;

/**
 * Uses the Angular example in a headless Chrome, with either Ajax engine: the list and edit
 * screens, and the date range picker in the booking dialog. The browser runs in a time zone
 * ahead of UTC, where a date picked at local midnight is the day before in UTC, so a day that
 * was sent as an instant would arrive a day early or be refused.
 */
@EnabledIfSystemProperty(named = "wicket.selenium", matches = "true")
class AngularRoomsSeleniumTest extends IslandSeleniumTestCase
{
	private static final String TIME_ZONE = "Europe/Amsterdam";

	private static final String DIALOG = ".booking-form";

	private static final DateTimeFormatter TYPED = DateTimeFormatter.ofPattern("M/d/yyyy",
		Locale.US);

	@Override
	protected String getManifest()
	{
		return "/META-INF/wicket-islands-angular/browser/.vite/manifest.json";
	}

	@ParameterizedTest
	@EnumSource(Engine.class)
	void aRoomIsEditedAndSavedBackToTheList(Engine engine)
	{
		open("angularrooms", engine);
		wait.until(driver -> texts(".room-row td:first-child").size() == 4);
		assertEquals(List.of("Aquarium", "Library", "Boardroom", "Studio"),
			texts(".room-row td:first-child"));

		driver.findElements(By.cssSelector(".room-row a")).get(1).click();
		WebElement name = wait.until(
			ExpectedConditions.visibilityOfElementLocated(By.cssSelector("input[name=name]")));
		wait.until(driver -> "Library".equals(name.getDomProperty("value")));

		WebElement capacity = driver.findElement(By.cssSelector("input[name=capacity]"));
		capacity.sendKeys(Keys.chord(Keys.CONTROL, "a"), "99");
		driver.findElement(By.cssSelector("button[type=submit]")).click();
		wait.until(ExpectedConditions.textToBePresentInElementLocated(
			By.cssSelector(".room-error"), "A room has between 1 and 50 seats."));
		assertNoBrowserErrors();

		capacity.sendKeys(Keys.chord(Keys.CONTROL, "a"), "6");
		name.sendKeys(Keys.chord(Keys.CONTROL, "a"), "Reading room");
		driver.findElement(By.cssSelector("button[type=submit]")).click();

		wait.until(driver -> texts(".room-row td:first-child").contains("Reading room"));
		assertEquals(List.of("Reading room", "6"),
			texts(".room-row:nth-child(2) td").subList(0, 2));
		assertNoLeakedIslands();
		assertNoBrowserErrors();
	}

	@ParameterizedTest
	@EnumSource(Engine.class)
	void bookingDatesAreValidatedAndKeptAsCalendarDays(Engine engine)
	{
		((ChromeDriver)driver).executeCdpCommand("Emulation.setTimezoneOverride",
			Map.of("timezoneId", TIME_ZONE));
		LocalDate today = LocalDate.now(ZoneId.of(TIME_ZONE));
		open("angularrooms/bookings", engine);

		openDialog();
		new Select(driver.findElement(By.cssSelector(DIALOG + " select")))
			.selectByVisibleText("Library");
		type(today.plusDays(5), today.plusDays(3));
		book();
		wait.until(ExpectedConditions.textToBePresentInElementLocated(
			By.cssSelector(DIALOG + " .date-range-error"),
			"The last day must come after the first."));
		assertNoBrowserErrors();

		LocalDate first = today.plusMonths(1).withDayOfMonth(2);
		driver.findElement(By.cssSelector(DIALOG + " mat-datepicker-toggle button")).click();
		WebElement next = wait.until(
			ExpectedConditions.elementToBeClickable(By.cssSelector(".mat-calendar-next-button")));
		assertEquals(1, driver.findElements(By.cssSelector(DIALOG + " .mat-calendar")).size(),
			"the calendar opened outside the dialog, whose focus trap takes its focus");
		next.click();
		// a datepicker that is still opening does not close when the range is complete
		wait.until(ExpectedConditions.invisibilityOfElementLocated(
			By.cssSelector(".mat-datepicker-content-animating")));
		pick(first);
		driver.switchTo().activeElement().sendKeys(Keys.ARROW_RIGHT, Keys.ARROW_RIGHT, Keys.ENTER);
		wait.until(ExpectedConditions.invisibilityOfElementLocated(
			By.cssSelector(".mat-calendar")));
		book();

		wait.until(ExpectedConditions.invisibilityOfElementLocated(By.cssSelector(DIALOG)));
		DateTimeFormatter days = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);
		wait.until(driver -> texts(".bookings td").equals(List.of("Library",
			first.format(days) + " - " + first.plusDays(2).format(days))));
		assertNoLeakedIslands();
		assertNoBrowserErrors();
	}

	private void openDialog()
	{
		driver.findElement(By.linkText("Book a room")).click();
		wait.until(ExpectedConditions.visibilityOfElementLocated(
			By.cssSelector(DIALOG + " input.mat-start-date")));
	}

	private void type(LocalDate start, LocalDate end)
	{
		WebElement startInput = driver.findElement(
			By.cssSelector(DIALOG + " input.mat-start-date"));
		startInput.sendKeys(start.format(TYPED));
		WebElement endInput = driver.findElement(By.cssSelector(DIALOG + " input.mat-end-date"));
		endInput.sendKeys(end.format(TYPED), Keys.TAB);
	}

	private void pick(LocalDate day)
	{
		String label = day.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US));
		wait.until(ExpectedConditions.elementToBeClickable(By.cssSelector(
			".mat-calendar-body-cell[aria-label='" + label + "']"))).click();
	}

	private void book()
	{
		driver.findElement(By.cssSelector(DIALOG + " .booking-buttons button")).click();
	}
}
