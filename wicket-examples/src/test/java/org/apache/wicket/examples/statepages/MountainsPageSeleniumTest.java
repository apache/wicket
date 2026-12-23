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

import java.time.Duration;
import java.util.List;

import org.apache.wicket.examples.AjaxEngineSelector.Engine;
import org.apache.wicket.examples.JettyTestCaseDecorator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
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
 * Drives the state pages example, whose page is restored from its state in every request, in a real
 * browser and with either Ajax engine.
 * <p>
 * Needs a browser, so it only runs with {@code -Dwicket.selenium=true}. It drives a headless
 * Chrome by default; {@code -Dwicket.selenium.browser=firefox} picks Firefox, and
 * {@code -Dwicket.selenium.firefox=<path>} the Firefox binary.
 */
@EnabledIfSystemProperty(named = "wicket.selenium", matches = "true")
class MountainsPageSeleniumTest extends JettyTestCaseDecorator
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
	void everythingSurvivesTheRestoredPage(Engine engine)
	{
		open(engine);

		driver.findElement(By.linkText("2")).click();
		waitForRows("Cho Oyu", "Dhaulagiri", "Manaslu", "Nanga Parbat", "Annapurna");

		driver.findElement(By.linkText("Manaslu")).click();
		wait.until(ExpectedConditions.textToBe(By.tagName("h2"), "Manaslu"));

		submitClimbers("many");
		wait.until(ExpectedConditions.presenceOfElementLocated(By.className("feedbackPanelERROR")));
		assertEquals("many", climbers().getDomProperty("value"));

		submitClimbers("4");
		wait.until(ExpectedConditions.textToBe(By.className("feedbackPanelINFO"),
			"Booked for 4 climbers"));

		driver.navigate().refresh();
		waitForRows("Cho Oyu", "Dhaulagiri", "Manaslu", "Nanga Parbat", "Annapurna");
		assertEquals("Manaslu", driver.findElement(By.tagName("h2")).getText());
		assertEquals("4", climbers().getDomProperty("value"));

		driver.findElement(By.linkText("Source code")).click();
		wait.until(ExpectedConditions.not(ExpectedConditions.titleIs("State pages")));
		driver.navigate().back();
		waitForRows("Cho Oyu", "Dhaulagiri", "Manaslu", "Nanga Parbat", "Annapurna");

		driver.findElement(By.cssSelector("input[name=filter]")).sendKeys("gash");
		waitForRows("Gasherbrum I", "Gasherbrum II");
		driver.findElement(By.linkText("Gasherbrum II")).click();
		wait.until(ExpectedConditions.textToBe(By.tagName("h2"), "Gasherbrum II"));
	}

	private void open(Engine engine)
	{
		driver.get(String.format("http://localhost:%d/wicket-examples/statepages", localPort));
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

	private void waitForRows(String... names)
	{
		wait.until(d -> d.findElements(By.cssSelector("main table a"))
			.stream()
			.map(WebElement::getText)
			.toList()
			.equals(List.of(names)));
	}

	private WebElement climbers()
	{
		return driver.findElement(By.cssSelector("input[name=climbers]"));
	}

	private void submitClimbers(String value)
	{
		climbers().clear();
		climbers().sendKeys(value);
		driver.findElement(By.cssSelector("button[name=book]")).click();
	}
}
