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
(function () {
	'use strict';

	const COMPANIES = ['Company 1', 'Company 2'];
	const MAX_YEARS = 20;

	// where WebSocketChart.html draws the axes
	const PLOT = { left: 45, top: 30, width: 585, height: 200, maxPrice: 1500 };

	const records = [{ year: '1999', prices: [0, 0] }];

	const addPrice = ({ year, field, value }) => {
		let record = records.find(candidate => candidate.year === year);
		if (!record) {
			record = { year, prices: [...records[records.length - 1].prices] };
			records.push(record);
		}
		record.prices[COMPANIES.indexOf(field)] = value;

		if (records.length > MAX_YEARS) {
			records.shift();
		}
	};

	const drawLine = company => {
		const step = PLOT.width / Math.max(records.length - 1, 1);
		const points = records.map((record, index) => {
			const x = PLOT.left + index * step;
			const y = PLOT.top + PLOT.height * (1 - record.prices[company] / PLOT.maxPrice);
			return `${x},${y}`;
		});
		Wicket.$(`chart_line_${company + 1}`).setAttribute('points', points.join(' '));
	};

	const createRow = record => {
		const row = document.createElement('tr');
		[record.year, ...record.prices].forEach(value => {
			row.insertCell().textContent = value;
		});
		return row;
	};

	const updateChart = () => {
		COMPANIES.forEach((name, company) => drawLine(company));
		Wicket.$('chart_first_year').textContent = records[0].year;
		Wicket.$('chart_last_year').textContent = records[records.length - 1].year;
		Wicket.$('chart_records').replaceChildren(...records.map(createRow));
	};

	Wicket.Event.subscribe('/websocket/open', updateChart);

	Wicket.Event.subscribe('/websocket/message', (jqEvent, message) => {
		const record = JSON.parse(message);
		if (record && record.year) {
			addPrice(record);
			updateChart();
		}
	});
})();
