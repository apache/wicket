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
package org.apache.wicket.examples.statepages;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.Duration;

import org.apache.wicket.examples.AjaxEngineSelector.Engine;
import org.apache.wicket.examples.JettyTestCaseDecorator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.Keys;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Uses the pages with orders, which are restored from the page store in every request, in a real
 * browser and with either Ajax engine.
 * <p>
 * Needs a browser, so it only runs with {@code -Dwicket.selenium=true}. It drives a headless
 * Chrome by default; {@code -Dwicket.selenium.browser=firefox} picks Firefox, and
 * {@code -Dwicket.selenium.firefox=<path>} the Firefox binary.
 */
@EnabledIfSystemProperty(named = "wicket.selenium", matches = "true")
class OrdersPageSeleniumTest extends JettyTestCaseDecorator
{
	private WebDriver driver;

	private WebDriverWait wait;

	@Override
	@BeforeEach
	public void before() throws Exception
	{
		super.before();

		driver = createDriver();
		wait = new WebDriverWait(driver, Duration.ofSeconds(10), Duration.ofMillis(20));
		wait.ignoring(StaleElementReferenceException.class);
	}

	private static WebDriver createDriver()
	{
		if ("firefox".equals(System.getProperty("wicket.selenium.browser")))
		{
			FirefoxOptions options = new FirefoxOptions().addArguments("-headless");
			String binary = System.getProperty("wicket.selenium.firefox");
			if (binary != null)
			{
				options.setBinary(binary);
			}
			return new FirefoxDriver(options);
		}
		return new ChromeDriver(new ChromeOptions().addArguments("--headless=new"));
	}

	@Override
	@AfterEach
	public void after() throws Exception
	{
		if (driver != null)
		{
			driver.quit();
		}
		super.after();
	}

	@ParameterizedTest
	@EnumSource(Engine.class)
	void statePage(Engine engine)
	{
		open(engine, "statepages");
		useOrders();
	}

	@ParameterizedTest
	@EnumSource(Engine.class)
	void ordinaryPage(Engine engine)
	{
		open(engine, "statepages/plain");
		useOrders();
	}

	private void useOrders()
	{
		waitForText("Showing 1 to 10 of 200");

		click(By.linkText("Total"));
		wait.until(d -> total(1) <= total(2) && total(2) <= total(3));
		click(By.linkText("2"));
		waitForText("Showing 11 to 20 of 200");

		String first = cell(1, 2).getText();
		String second = cell(2, 2).getText();
		cell(1, 1).findElement(By.tagName("input")).click();
		waitForText("Ship selected (1)");
		cell(2, 1).findElement(By.tagName("input")).click();
		waitForText("Ship selected (2)");
		click(button("Ship selected"));
		waitForText("Orders shipped: 2");
		waitForText("Ship selected (0)");
		assertEquals("SHIPPED", cell(1, 5).getText());
		assertEquals("SHIPPED", cell(2, 5).getText());

		cell(1, 7).findElement(By.tagName("a")).click();
		waitForText("Order " + first + ": SHIPPED");
		cell(2, 7).findElement(By.tagName("a")).click();
		waitForText("Order " + second + ": SHIPPED");
		click(By.cssSelector(".tab1 a"));
		waitForText(cell(2, 3).getText() + ", ");

		click(button("Edit"));
		note().sendKeys("ASAP");
		click(button("Save"));
		wait.until(ExpectedConditions.presenceOfElementLocated(By.className("feedbackPanelERROR")));
		assertEquals("ASAP", note().getDomProperty("value"));

		driver.navigate().refresh();
		assertEquals("ASAP", note().getDomProperty("value"), "the dialog is still open");
		note().clear();
		note().sendKeys("Call first");
		click(button("Save"));
		waitForText("Saved order " + second);
		waitForText("Call first");
		assertEquals(0, driver.findElements(By.className("modal-dialog")).size());

		click(button("Edit"));
		note().sendKeys(Keys.ESCAPE);
		wait.until(d -> d.findElements(By.className("modal-dialog")).isEmpty());

		driver.navigate().refresh();
		waitForText("Showing 11 to 20 of 200");
		assertEquals(second, cell(2, 2).getText());
		waitForText(cell(2, 3).getText() + ", ");

		driver.findElement(By.cssSelector("input[name$=customerFilter]")).sendKeys("acme");
		wait.until(d -> cell(1, 3).getText().equals("Acme"));
		assertFalse(driver.findElement(By.tagName("main")).getText().contains(" of 200"));
	}

	private WebElement note()
	{
		return wait.until(ExpectedConditions.elementToBeClickable(By.tagName("textarea")));
	}

	private WebElement cell(int row, int column)
	{
		return driver.findElement(By.cssSelector("table.dataview tbody tr:nth-child(" + row +
			") td:nth-child(" + column + ")"));
	}

	private double total(int row)
	{
		return Double.parseDouble(cell(row, 6).getText().replace(",", ""));
	}

	private static By button(String text)
	{
		return By.xpath("//button[contains(., '" + text + "')]");
	}

	private void click(By by)
	{
		wait.until(ExpectedConditions.elementToBeClickable(by)).click();
	}

	private void waitForText(String text)
	{
		wait.until(d -> d.findElement(By.tagName("main")).getText().contains(text));
	}

	private void open(Engine engine, String path)
	{
		driver.get(String.format("http://localhost:%d/wicket-examples/%s", localPort,
			path));
		if (isJQueryLoaded() != (engine == Engine.JQUERY))
		{
			WebElement toggle = driver.findElement(By.partialLinkText("switch to"));
			toggle.click();
			wait.until(ExpectedConditions.stalenessOf(toggle));
		}
		assertEquals(engine == Engine.JQUERY, isJQueryLoaded(), "the Ajax engine");
	}

	private boolean isJQueryLoaded()
	{
		return (Boolean)((JavascriptExecutor)driver)
			.executeScript("return typeof window.jQuery === 'function';");
	}
}
